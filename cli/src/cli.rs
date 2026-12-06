use crate::agent::{run_agent_turn, AgentEvent, Session};
use crate::config::{data_dir, ApprovalMode, NimbusConfig};
use anyhow::Result;
use reqwest::Client;
use rustyline::error::ReadlineError;
use rustyline::DefaultEditor;
use std::io::{self, Write};
use std::path::PathBuf;
use std::process::Command;

const CYAN: &str = "\x1b[36m";
const GREEN: &str = "\x1b[32m";
const RED: &str = "\x1b[31m";
const YELLOW: &str = "\x1b[33m";
const DIM: &str = "\x1b[2m";
const BOLD: &str = "\x1b[1m";
const RESET: &str = "\x1b[0m";

#[derive(Default)]
struct StreamPrinter {
    in_thinking: bool,
    printed_text: bool,
}

impl StreamPrinter {
    fn handle(&mut self, event: AgentEvent) {
        match event {
            AgentEvent::ThinkingDelta { delta } => {
                if !self.in_thinking {
                    print!("\n{DIM}[thinking] ");
                    self.in_thinking = true;
                }
                print!("{delta}");
                let _ = io::stdout().flush();
            }
            AgentEvent::TextDelta { delta } => {
                if self.in_thinking {
                    println!("{RESET}\n");
                    self.in_thinking = false;
                } else if !self.printed_text {
                    println!();
                }
                self.printed_text = true;
                print!("{delta}");
                let _ = io::stdout().flush();
            }
            AgentEvent::AssistantMessageEnd { usage } => {
                if self.in_thinking {
                    println!("{RESET}");
                    self.in_thinking = false;
                }
                if self.printed_text {
                    println!();
                    self.printed_text = false;
                }
                if let Some(u) = usage {
                    println!(
                        "{DIM}tokens: {} in / {} out{RESET}",
                        u.input_tokens, u.output_tokens
                    );
                }
            }
            AgentEvent::ApprovalRequired { .. } => {}
            AgentEvent::ToolStarted {
                tool_name,
                arguments,
                ..
            } => {
                println!("{YELLOW}▶ {tool_name}{RESET} {DIM}{arguments}{RESET}");
            }
            AgentEvent::ToolFinished {
                tool_name, outcome, ..
            } => {
                let badge = if outcome.ok {
                    format!("{GREEN}✓ {tool_name}{RESET}")
                } else {
                    format!("{RED}✗ {tool_name}{RESET}")
                };
                println!("{badge}");
                if let Some(diff) = outcome.diff {
                    print_colored_diff(&diff);
                }
            }
            AgentEvent::TurnComplete { .. } => {}
            AgentEvent::Error { message } => {
                if self.in_thinking {
                    println!("{RESET}");
                    self.in_thinking = false;
                }
                eprintln!("{RED}error:{RESET} {message}");
            }
        }
    }
}

pub async fn run_interactive(
    config: &NimbusConfig,
    workspace: PathBuf,
    provider: String,
    model: String,
    mode: ApprovalMode,
) -> Result<()> {
    let client = build_http_client()?;
    let mut session = Session::new(workspace.clone(), provider, model, mode);

    println!(
        "{BOLD}{CYAN}Nimbus v{}{RESET} {DIM}• workspace: {} • {}:{} • mode: {}{RESET}",
        env!("CARGO_PKG_VERSION"),
        workspace.display(),
        session.provider,
        session.model,
        session.approval_mode.as_str()
    );
    println!(
        "{DIM}Live SSE streaming • /help for commands • /undo to revert edits • /diff for git diff{RESET}\n"
    );

    let mut rl = DefaultEditor::new()?;
    let history_path = data_dir().join("history.txt");
    let _ = rl.load_history(&history_path);

    loop {
        let prompt = format!("{BOLD}{CYAN}nimbus>{RESET} ");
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

                let mut printer = StreamPrinter::default();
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
    let mut printer = StreamPrinter::default();
    run_agent_turn(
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
    .await
}

fn handle_slash_command(line: &str, config: &NimbusConfig, session: &mut Session) -> bool {
    let mut parts = line.split_whitespace();
    let cmd = parts.next().unwrap_or_default();
    match cmd {
        "/exit" | "/quit" => return true,
        "/help" => {
            println!("{BOLD}Commands:{RESET}");
            println!("  /provider <name>   Switch provider (gemini, openai, openrouter, anthropic, ollama)");
            println!("  /model <name>      Switch model ID");
            println!("  /mode <mode>       Switch approval mode (suggest | auto-edit | full-auto)");
            println!("  /undo              Revert the last file edit made by Nimbus");
            println!("  /diff              Show colored git diff in the workspace");
            println!("  /sessions          List saved sessions");
            println!("  /resume <prefix>   Resume a saved session by ID prefix");
            println!("  /clear             Start a fresh session");
            println!("  /status            Show current session state");
            println!("  /exit              Quit Nimbus");
        }
        "/provider" => {
            if let Some(p) = parts.next() {
                if let Ok(cfg) = config.get_provider(p) {
                    session.provider = p.to_string();
                    session.model = cfg.default_model.clone();
                    println!("{GREEN}Switched to {p}:{}{RESET}", session.model);
                } else {
                    println!("{RED}Unknown provider '{p}'{RESET}");
                }
            } else {
                let mut names: Vec<&String> = config.providers.keys().collect();
                names.sort();
                println!("Available providers: {:?}", names);
            }
        }
        "/model" => {
            if let Some(m) = parts.next() {
                session.model = m.to_string();
                println!("{GREEN}Model set to {m}{RESET}");
            } else {
                println!("Current model: {}", session.model);
            }
        }
        "/mode" => {
            if let Some(m) = parts.next().and_then(ApprovalMode::parse) {
                session.approval_mode = m;
                println!("{GREEN}Approval mode set to {}{RESET}", m.as_str());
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
                        "{GREEN}Resumed session {} ({}){RESET}",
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
            println!("{GREEN}Session cleared.{RESET}");
        }
        "/status" => {
            println!(
                "Session {} | {}:{} | mode={} | messages={} | undo_stack={}",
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
    println!("\n{BOLD}{YELLOW}Approval required for {tool_name}{RESET}");
    if let Some(p) = preview {
        print_colored_diff(p);
    } else {
        println!("{DIM}{args}{RESET}");
    }
    print!("{BOLD}Allow? [y/N]:{RESET} ");
    let _ = io::stdout().flush();
    let mut ans = String::new();
    if io::stdin().read_line(&mut ans).is_err() {
        return false;
    }
    matches!(ans.trim().to_lowercase().as_str(), "y" | "yes")
}

pub fn build_http_client() -> Result<Client> {
    Ok(Client::builder()
        .user_agent("nimbus-cli/0.2.0")
        .build()?)
}
