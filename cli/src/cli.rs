use crate::agent::{run_agent_turn, AgentEvent, Session};
use crate::config::{data_dir, ApprovalMode, NimbusConfig};
use anyhow::Result;
use reqwest::Client;
use rustyline::error::ReadlineError;
use rustyline::DefaultEditor;
use std::io::{self, IsTerminal, Write};
use std::path::{Path, PathBuf};
use std::process::Command;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};

const CYAN: &str = "\x1b[36m";
const BRIGHT_CYAN: &str = "\x1b[96m";
const GREEN: &str = "\x1b[32m";
const RED: &str = "\x1b[31m";
const YELLOW: &str = "\x1b[33m";
const MAGENTA: &str = "\x1b[35m";
const DIM: &str = "\x1b[2m";
const BOLD: &str = "\x1b[1m";
const RESET: &str = "\x1b[0m";

struct Spinner {
    stop: Arc<AtomicBool>,
    handle: Option<tokio::task::JoinHandle<()>>,
    active: bool,
}

impl Spinner {
    fn start(label: &str) -> Self {
        let is_tty = io::stdout().is_terminal();
        if !is_tty {
            return Self {
                stop: Arc::new(AtomicBool::new(true)),
                handle: None,
                active: false,
            };
        }
        let stop = Arc::new(AtomicBool::new(false));
        let stop_flag = stop.clone();
        let text = label.to_string();
        let handle = tokio::spawn(async move {
            const FRAMES: &[&str] = &["⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"];
            let started = Instant::now();
            let mut idx = 0usize;
            while !stop_flag.load(Ordering::Relaxed) {
                let elapsed = started.elapsed().as_secs_f32();
                print!(
                    "\r\x1b[2K{BRIGHT_CYAN}{}{RESET} {DIM}{} ({:.1}s){RESET}",
                    FRAMES[idx % FRAMES.len()],
                    text,
                    elapsed
                );
                let _ = io::stdout().flush();
                idx += 1;
                tokio::time::sleep(Duration::from_millis(80)).await;
            }
        });
        Self {
            stop,
            handle: Some(handle),
            active: true,
        }
    }

    fn clear(&mut self) {
        if self.active {
            self.stop.store(true, Ordering::Relaxed);
            if let Some(h) = self.handle.take() {
                h.abort();
            }
            print!("\r\x1b[2K");
            let _ = io::stdout().flush();
            self.active = false;
        }
    }
}

impl Drop for Spinner {
    fn drop(&mut self) {
        self.clear();
    }
}

struct StreamPrinter {
    spinner: Option<Spinner>,
    in_thinking: bool,
    thinking_at_line_start: bool,
    printed_text: bool,
    turn_started: Instant,
    tool_started: Option<Instant>,
    tool_count: usize,
    streamed_chars: usize,
    total_in_tokens: u64,
    total_out_tokens: u64,
}

impl StreamPrinter {
    fn new() -> Self {
        Self {
            spinner: Some(Spinner::start("Thinking")),
            in_thinking: false,
            thinking_at_line_start: true,
            printed_text: false,
            turn_started: Instant::now(),
            tool_started: None,
            tool_count: 0,
            streamed_chars: 0,
            total_in_tokens: 0,
            total_out_tokens: 0,
        }
    }

    fn stop_spinner(&mut self) {
        if let Some(mut s) = self.spinner.take() {
            s.clear();
        }
    }

    fn handle(&mut self, event: AgentEvent) {
        match event {
            AgentEvent::ThinkingDelta { delta } => {
                self.stop_spinner();
                if !self.in_thinking {
                    println!("\n{DIM}╭─ thinking{RESET}");
                    self.in_thinking = true;
                    self.thinking_at_line_start = true;
                }
                for ch in delta.chars() {
                    if self.thinking_at_line_start {
                        print!("{DIM}│ ");
                        self.thinking_at_line_start = false;
                    }
                    if ch == '\n' {
                        println!("{RESET}");
                        self.thinking_at_line_start = true;
                    } else {
                        print!("{ch}");
                    }
                }
                let _ = io::stdout().flush();
            }
            AgentEvent::TextDelta { delta } => {
                self.stop_spinner();
                if self.in_thinking {
                    if !self.thinking_at_line_start {
                        println!("{RESET}");
                    }
                    println!("{DIM}╰─{RESET}\n");
                    self.in_thinking = false;
                } else if !self.printed_text {
                    println!();
                }
                self.printed_text = true;
                self.streamed_chars += delta.chars().count();
                print!("{delta}");
                let _ = io::stdout().flush();
            }
            AgentEvent::AssistantMessageEnd { usage } => {
                self.stop_spinner();
                if self.in_thinking {
                    if !self.thinking_at_line_start {
                        println!("{RESET}");
                    }
                    println!("{DIM}╰─{RESET}");
                    self.in_thinking = false;
                }
                if self.printed_text {
                    println!();
                    self.printed_text = false;
                }
                if let Some(u) = usage {
                    self.total_in_tokens += u.input_tokens;
                    self.total_out_tokens += u.output_tokens;
                }
            }
            AgentEvent::ApprovalRequired { .. } => {
                self.stop_spinner();
            }
            AgentEvent::ToolStarted {
                tool_name,
                arguments,
                ..
            } => {
                self.stop_spinner();
                self.tool_count += 1;
                self.tool_started = Some(Instant::now());
                let summary = format_tool_summary(&tool_name, &arguments);
                println!("\n{YELLOW}╭ {BOLD}{tool_name}{RESET}  {DIM}{summary}{RESET}");
                let _ = io::stdout().flush();
            }
            AgentEvent::ToolFinished {
                tool_name, outcome, ..
            } => {
                let elapsed_ms = self
                    .tool_started
                    .take()
                    .map(|t| t.elapsed().as_millis())
                    .unwrap_or(0);
                let lines = outcome.output.lines().count();
                if outcome.ok {
                    println!(
                        "{GREEN}╰ ✓ {tool_name}{RESET} {DIM}· {elapsed_ms}ms · {lines} lines{RESET}"
                    );
                } else {
                    let first_err = outcome
                        .output
                        .lines()
                        .next()
                        .unwrap_or("failed")
                        .chars()
                        .take(90)
                        .collect::<String>();
                    println!(
                        "{RED}╰ ✗ {tool_name}{RESET} {DIM}· {elapsed_ms}ms · {first_err}{RESET}"
                    );
                }
                if let Some(diff) = outcome.diff {
                    print_colored_diff(&diff);
                }
                self.spinner = Some(Spinner::start("Thinking"));
            }
            AgentEvent::TurnComplete { .. } => {
                self.stop_spinner();
                let secs = self.turn_started.elapsed().as_secs_f64().max(0.001);
                let mut meta = vec![format!("{:.2}s", secs)];
                if self.tool_count > 0 {
                    meta.push(format!(
                        "{} {}",
                        self.tool_count,
                        if self.tool_count == 1 { "tool" } else { "tools" }
                    ));
                }
                if self.total_in_tokens > 0 || self.total_out_tokens > 0 {
                    let tps = (self.total_out_tokens as f64 / secs).round() as u64;
                    meta.push(format!(
                        "{} in / {} out (~{} tok/s)",
                        self.total_in_tokens, self.total_out_tokens, tps
                    ));
                } else if self.streamed_chars > 0 {
                    let est_toks = (self.streamed_chars / 4).max(1) as f64;
                    let tps = (est_toks / secs).round() as u64;
                    meta.push(format!("~{} tok/s", tps));
                }
                println!("{DIM}─ {} ─{RESET}", meta.join(" · "));
            }
            AgentEvent::Error { message } => {
                self.stop_spinner();
                if self.in_thinking {
                    println!("{RESET}");
                    self.in_thinking = false;
                }
                eprintln!("{RED}error:{RESET} {message}");
            }
        }
    }
}

fn format_tool_summary(name: &str, args: &serde_json::Value) -> String {
    let pick = match name {
        "read_file" | "write_file" | "apply_patch" => args.get("path").and_then(|v| v.as_str()),
        "run_shell" => args.get("command").and_then(|v| v.as_str()),
        "grep_search" => args.get("pattern").and_then(|v| v.as_str()),
        "list_files" => args.get("path").and_then(|v| v.as_str()).or(Some(".")),
        _ => None,
    };
    let raw = pick.map(ToString::to_string).unwrap_or_else(|| args.to_string());
    if raw.chars().count() > 72 {
        let short: String = raw.chars().take(69).collect();
        format!("{short}...")
    } else {
        raw
    }
}

fn detect_git_branch(workspace: &Path) -> Option<String> {
    let out = Command::new("git")
        .args(["rev-parse", "--abbrev-ref", "HEAD"])
        .current_dir(workspace)
        .output()
        .ok()?;
    if !out.status.success() {
        return None;
    }
    let b = String::from_utf8_lossy(&out.stdout).trim().to_string();
    if b.is_empty() { None } else { Some(b) }
}

fn print_banner(config: &NimbusConfig, session: &Session) {
    let branch = detect_git_branch(&session.workspace)
        .map(|b| format!(" {MAGENTA}({b}){RESET}"))
        .unwrap_or_default();
    let key_badge = config
        .providers
        .get(&session.provider)
        .and_then(|p| p.resolve_api_key())
        .map(|_| format!("{GREEN}key OK{RESET}"))
        .unwrap_or_else(|| format!("{YELLOW}no key -> /key {} <API_KEY>{RESET}", session.provider));

    println!("{BRIGHT_CYAN}╭─ {BOLD}Nimbus v{}{RESET}{BRIGHT_CYAN} ───────────────────────────────────────────{RESET}", env!("CARGO_PKG_VERSION"));
    println!("{BRIGHT_CYAN}│{RESET} {DIM}workspace{RESET}  {}{}", session.workspace.display(), branch);
    println!(
        "{BRIGHT_CYAN}│{RESET} {DIM}model    {RESET}  {BOLD}{}{RESET}:{CYAN}{}{RESET}  [{}]",
        session.provider, session.model, key_badge
    );
    println!(
        "{BRIGHT_CYAN}│{RESET} {DIM}mode     {RESET}  {}  {DIM}·  /help  /providers  /key  /diff  /undo{RESET}",
        session.approval_mode.as_str()
    );
    println!("{BRIGHT_CYAN}╰────────────────────────────────────────────────────────────{RESET}\n");
}

pub async fn run_interactive(
    config: &mut NimbusConfig,
    workspace: PathBuf,
    provider: String,
    model: String,
    mode: ApprovalMode,
) -> Result<()> {
    let client = build_http_client()?;
    let mut session = Session::new(workspace.clone(), provider, model, mode);

    print_banner(config, &session);

    let mut rl = DefaultEditor::new()?;
    let history_path = data_dir().join("history.txt");
    let _ = rl.load_history(&history_path);

    loop {
        let prompt = format!("{BOLD}{BRIGHT_CYAN}›{RESET} ");
        match rl.readline(&prompt) {
            Ok(line) => {
                let trimmed = line.trim();
                if trimmed.is_empty() {
                    continue;
                }
                let _ = rl.add_history_entry(trimmed);

                if trimmed.starts_with('/') {
                    if handle_slash_command(trimmed, config, &mut session) {
                        break;
                    }
                    continue;
                }

                let mut printer = StreamPrinter::new();
                let res = run_agent_turn(
                    &client,
                    config,
                    &mut session,
                    trimmed.to_string(),
                    |evt| printer.handle(evt),
                    |call, preview| {
                        let name = call.name.clone();
                        let args = call.arguments.clone();
                        async move { prompt_approval(&name, &args, preview.as_deref()) }
                    },
                )
                .await;

                if let Err(err) = res {
                    printer.stop_spinner();
                    eprintln!("{RED}error:{RESET} {err}");
                }
                println!();
            }
            Err(ReadlineError::Interrupted) => {
                println!("{DIM}^C (type /exit or Ctrl+D to quit){RESET}");
            }
            Err(ReadlineError::Eof) => {
                println!();
                break;
            }
            Err(err) => {
                eprintln!("{RED}input error:{RESET} {err}");
                break;
            }
        }
    }

    if let Some(parent) = history_path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    let _ = rl.save_history(&history_path);
    Ok(())
}

pub async fn run_one_shot(
    config: &NimbusConfig,
    workspace: PathBuf,
    provider: String,
    model: String,
    mode: ApprovalMode,
    prompt: String,
) -> Result<()> {
    let client = build_http_client()?;
    let mut session = Session::new(workspace, provider, model, mode);
    let mut printer = StreamPrinter::new();
    let res = run_agent_turn(
        &client,
        config,
        &mut session,
        prompt,
        |evt| printer.handle(evt),
        |call, preview| {
            let name = call.name.clone();
            let args = call.arguments.clone();
            async move { prompt_approval(&name, &args, preview.as_deref()) }
        },
    )
    .await;
    printer.stop_spinner();
    res
}

fn handle_slash_command(line: &str, config: &mut NimbusConfig, session: &mut Session) -> bool {
    let mut parts = line.split_whitespace();
    let cmd = parts.next().unwrap_or_default();
    match cmd {
        "/exit" | "/quit" => return true,
        "/help" => {
            println!("{BOLD}Commands:{RESET}");
            println!("  {CYAN}/providers{RESET}                  List all 20 built-in providers & key status");
            println!("  {CYAN}/provider <name>{RESET}            Switch active provider");
            println!("  {CYAN}/key <provider> <api_key>{RESET}   Save API key to config.toml & switch");
            println!("  {CYAN}/models{RESET}                     List models for current provider");
            println!("  {CYAN}/model <name>{RESET}               Switch model ID");
            println!("  {CYAN}/mode <mode>{RESET}                suggest | auto-edit | full-auto");
            println!("  {CYAN}/undo{RESET}                       Revert last file edit");
            println!("  {CYAN}/diff{RESET}                       Show colored git diff");
            println!("  {CYAN}/sessions{RESET} / {CYAN}/resume <id>{RESET}   Manage saved sessions");
            println!("  {CYAN}/clear{RESET} / {CYAN}/status{RESET} / {CYAN}/exit{RESET}   Session controls");
        }
        "/providers" => {
            let mut names: Vec<&String> = config.providers.keys().collect();
            names.sort();
            for name in names {
                let p = &config.providers[name];
                let active = if *name == session.provider { "*" } else { " " };
                let badge = if p.resolve_api_key().is_some() {
                    format!("{GREEN}key OK{RESET}")
                } else {
                    format!("{DIM}no key{RESET}")
                };
                println!(
                    " {BRIGHT_CYAN}{active}{RESET} {BOLD}{:<12}{RESET} [{}]  {DIM}{}{RESET}",
                    name, badge, p.default_model
                );
            }
        }
        "/provider" => {
            if let Some(p) = parts.next() {
                if let Ok(cfg) = config.get_provider(p) {
                    session.provider = p.to_string();
                    session.model = cfg.default_model.clone();
                    println!("{GREEN}✓ Switched to {p}:{}{RESET}", session.model);
                } else {
                    println!("{RED}Unknown provider '{p}'. Run /providers to list all.{RESET}");
                }
            } else {
                println!("Active provider: {BOLD}{}{RESET} (run /providers to list all)", session.provider);
            }
        }
        "/key" => {
            let Some(p) = parts.next() else {
                println!("Usage: /key <provider> <api_key> [base_url]");
                return false;
            };
            let Some(key) = parts.next() else {
                println!("Usage: /key <provider> <api_key> [base_url]");
                return false;
            };
            let base_url = parts.next().map(ToString::to_string);
            match config.set_api_key(p, key.to_string(), base_url) {
                Ok(path) => {
                    if let Ok(pcfg) = config.get_provider(p) {
                        session.provider = p.to_string();
                        session.model = pcfg.default_model.clone();
                    }
                    println!(
                        "{GREEN}✓ Saved key for {p} in {} (active: {}:{}{RESET})",
                        path.display(),
                        session.provider,
                        session.model
                    );
                }
                Err(e) => println!("{RED}{e}{RESET}"),
            }
        }
        "/models" => {
            if let Ok(pcfg) = config.get_provider(&session.provider) {
                println!("{BOLD}Models for {}:{RESET}", session.provider);
                for m in &pcfg.models {
                    let mark = if *m == session.model { "*" } else { " " };
                    println!(" {BRIGHT_CYAN}{mark}{RESET} {m}");
                }
            }
        }
        "/model" => {
            if let Some(m) = parts.next() {
                session.model = m.to_string();
                println!("{GREEN}✓ Model set to {m}{RESET}");
            } else {
                println!("Current model: {BOLD}{}{RESET}", session.model);
            }
        }
        "/mode" => {
            if let Some(m) = parts.next().and_then(ApprovalMode::parse) {
                session.approval_mode = m;
                println!("{GREEN}✓ Approval mode set to {}{RESET}", m.as_str());
            } else {
                println!("Usage: /mode suggest | auto-edit | full-auto");
            }
        }
        "/undo" => match session.undo_last_edit() {
            Ok(res) => {
                println!("{GREEN}✓ {}{RESET}", res.action);
                print_colored_diff(&res.diff);
            }
            Err(e) => println!("{YELLOW}{e}{RESET}"),
        },
        "/diff" => {
            let out = Command::new("git")
                .args(["diff"])
                .current_dir(&session.workspace)
                .output();
            match out {
                Ok(o) if o.status.success() => {
                    let text = String::from_utf8_lossy(&o.stdout);
                    if text.trim().is_empty() {
                        println!("{DIM}Working tree has no unstaged git diff.{RESET}");
                    } else {
                        print_colored_diff(&text);
                    }
                }
                Ok(o) => println!("{RED}{}{RESET}", String::from_utf8_lossy(&o.stderr).trim()),
                Err(e) => println!("{RED}git failed: {e}{RESET}"),
            }
        }
        "/sessions" => {
            let list = Session::load_all();
            if list.is_empty() {
                println!("{DIM}No saved sessions yet.{RESET}");
            } else {
                for s in list.iter().take(15) {
                    println!(
                        "  {CYAN}{}{RESET}  {DIM}{}{RESET}  {} ({}:{})",
                        &s.id[..8.min(s.id.len())],
                        s.updated_at.format("%Y-%m-%d %H:%M"),
                        s.title,
                        s.provider,
                        s.model
                    );
                }
            }
        }
        "/resume" => {
            if let Some(prefix) = parts.next() {
                let list = Session::load_all();
                if let Some(found) = list.into_iter().find(|s| s.id.starts_with(prefix)) {
                    println!(
                        "{GREEN}✓ Resumed session {} ({}){RESET}",
                        &found.id[..8.min(found.id.len())],
                        found.title
                    );
                    *session = found;
                } else {
                    println!("{RED}No session matching '{prefix}'{RESET}");
                }
            } else {
                println!("Usage: /resume <id-prefix>");
            }
        }
        "/clear" => {
            *session = Session::new(
                session.workspace.clone(),
                session.provider.clone(),
                session.model.clone(),
                session.approval_mode,
            );
            println!("{GREEN}✓ Session cleared.{RESET}");
        }
        "/status" => {
            println!(
                "Session {CYAN}{}{RESET} | {BOLD}{}{RESET}:{} | mode={} | messages={} | undo_stack={}",
                &session.id[..8.min(session.id.len())],
                session.provider,
                session.model,
                session.approval_mode.as_str(),
                session.messages.len(),
                session.checkpoints.len()
            );
        }
        _ => println!("{YELLOW}Unknown command '{cmd}'. Type /help.{RESET}"),
    }
    false
}

fn print_colored_diff(diff: &str) {
    for line in diff.lines() {
        if line.starts_with('+') && !line.starts_with("+++") {
            println!("{GREEN}{line}{RESET}");
        } else if line.starts_with('-') && !line.starts_with("---") {
            println!("{RED}{line}{RESET}");
        } else if line.starts_with("@@") {
            println!("{CYAN}{line}{RESET}");
        } else {
            println!("{DIM}{line}{RESET}");
        }
    }
}

fn prompt_approval(tool_name: &str, args: &serde_json::Value, preview: Option<&str>) -> bool {
    println!("\n{BOLD}{YELLOW}╭ Approval required: {tool_name}{RESET}");
    if let Some(p) = preview {
        print_colored_diff(p);
    } else {
        println!("{DIM}│ {args}{RESET}");
    }
    print!("{BOLD}{YELLOW}╰ Allow? [y/N]:{RESET} ");
    let _ = io::stdout().flush();
    let mut ans = String::new();
    if io::stdin().read_line(&mut ans).is_err() {
        return false;
    }
    matches!(ans.trim().to_lowercase().as_str(), "y" | "yes")
}

pub fn build_http_client() -> Result<Client> {
    Ok(Client::builder()
        .user_agent(concat!("nimbus-cli/", env!("CARGO_PKG_VERSION")))
        .tcp_nodelay(true)
        .pool_idle_timeout(Duration::from_secs(90))
        .pool_max_idle_per_host(8)
        .build()?)
}
