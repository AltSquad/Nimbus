use crate::config::{resolve_workspace_path, ApprovalMode};
use anyhow::{Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use similar::TextDiff;
use std::fs;
use std::path::Path;
use std::time::Duration;
use tokio::process::Command;
use walkdir::WalkDir;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ToolDefinition {
    pub name: String,
    pub description: String,
    pub parameters: Value,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ToolCall {
    pub id: String,
    pub name: String,
    pub arguments: Value,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ToolOutcome {
    pub ok: bool,
    pub output: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub diff: Option<String>,
}

pub fn builtin_tools() -> Vec<ToolDefinition> {
    vec![
        ToolDefinition {
            name: "read_file".into(),
            description: "Read a UTF-8 file from the workspace with optional 1-indexed line range.".into(),
            parameters: json!({
                "type": "object",
                "properties": {
                    "path": { "type": "string", "description": "Path relative to workspace root" },
                    "start_line": { "type": "integer", "description": "Optional 1-indexed start line" },
                    "end_line": { "type": "integer", "description": "Optional 1-indexed inclusive end line" }
                },
                "required": ["path"]
            }),
        },
        ToolDefinition {
            name: "write_file".into(),
            description: "Create or overwrite a file in the workspace.".into(),
            parameters: json!({
                "type": "object",
                "properties": {
                    "path": { "type": "string", "description": "Path relative to workspace root" },
                    "content": { "type": "string", "description": "Full file content to write" }
                },
                "required": ["path", "content"]
            }),
        },
        ToolDefinition {
            name: "apply_patch".into(),
            description: "Replace an exact text snippet inside an existing workspace file.".into(),
            parameters: json!({
                "type": "object",
                "properties": {
                    "path": { "type": "string", "description": "Path relative to workspace root" },
                    "old_text": { "type": "string", "description": "Exact existing text to replace" },
                    "new_text": { "type": "string", "description": "Replacement text" }
                },
                "required": ["path", "old_text", "new_text"]
            }),
        },
        ToolDefinition {
            name: "list_files".into(),
            description: "List files in the workspace (skips .git, target, node_modules).".into(),
            parameters: json!({
                "type": "object",
                "properties": {
                    "path": { "type": "string", "description": "Optional subdirectory relative to workspace" },
                    "max_depth": { "type": "integer", "description": "Maximum directory depth (default 4)" }
                }
            }),
        },
        ToolDefinition {
            name: "grep_search".into(),
            description: "Search for a literal text pattern across workspace files.".into(),
            parameters: json!({
                "type": "object",
                "properties": {
                    "pattern": { "type": "string", "description": "Text to search for" },
                    "path": { "type": "string", "description": "Optional subdirectory relative to workspace" }
                },
                "required": ["pattern"]
            }),
        },
        ToolDefinition {
            name: "run_shell".into(),
            description: "Execute a shell command in the workspace root directory.".into(),
            parameters: json!({
                "type": "object",
                "properties": {
                    "command": { "type": "string", "description": "Shell command to execute in workspace (bash/sh on Unix, powershell/cmd on Windows)" }
                },
                "required": ["command"]
            }),
        },
    ]
}

pub fn needs_approval(tool_name: &str, mode: ApprovalMode) -> bool {
    match mode {
        ApprovalMode::FullAuto => false,
        ApprovalMode::AutoEdit => tool_name == "run_shell",
        ApprovalMode::Suggest => matches!(tool_name, "write_file" | "apply_patch" | "run_shell"),
    }
}

pub fn preview_tool_call(workspace: &Path, call: &ToolCall) -> Option<String> {
    match call.name.as_str() {
        "write_file" => {
            let rel = call.arguments.get("path")?.as_str()?;
            let new_content = call.arguments.get("content")?.as_str()?;
            let full = resolve_workspace_path(workspace, rel).ok()?;
            let old_content = fs::read_to_string(&full).unwrap_or_default();
            Some(unified_diff(rel, &old_content, new_content))
        }
        "apply_patch" => {
            let rel = call.arguments.get("path")?.as_str()?;
            let old_text = call.arguments.get("old_text")?.as_str()?;
            let new_text = call.arguments.get("new_text")?.as_str()?;
            let full = resolve_workspace_path(workspace, rel).ok()?;
            let current = fs::read_to_string(&full).ok()?;
            if !current.contains(old_text) {
                return Some(format!("[patch warning] old_text not found in {rel}"));
            }
            let updated = current.replacen(old_text, new_text, 1);
            Some(unified_diff(rel, &current, &updated))
        }
        "run_shell" => {
            let cmd = call.arguments.get("command")?.as_str()?;
            Some(format!("$ {cmd}"))
        }
        _ => None,
    }
}

pub fn unified_diff(label: &str, old: &str, new: &str) -> String {
    let diff = TextDiff::from_lines(old, new);
    let mut out = String::new();
    out.push_str(&format!("--- a/{label}\n+++ b/{label}\n"));
    for hunk in diff.unified_diff().context_radius(3).iter_hunks() {
        out.push_str(&hunk.to_string());
    }
    if out.len() > 8000 {
        out.truncate(8000);
        out.push_str("\n... [diff truncated]");
    }
    out
}

pub async fn execute_tool(
    workspace: &Path,
    call: &ToolCall,
    shell_timeout_secs: u64,
) -> ToolOutcome {
    match execute_tool_inner(workspace, call, shell_timeout_secs).await {
        Ok(outcome) => outcome,
        Err(err) => ToolOutcome {
            ok: false,
            output: format!("Error executing {}: {}", call.name, err),
            diff: None,
        },
    }
}

async fn execute_tool_inner(
    workspace: &Path,
    call: &ToolCall,
    shell_timeout_secs: u64,
) -> Result<ToolOutcome> {
    match call.name.as_str() {
        "read_file" => {
            let rel = call.arguments["path"]
                .as_str()
                .context("Missing 'path' argument")?;
            let full = resolve_workspace_path(workspace, rel)?;
            let raw = fs::read_to_string(&full)
                .with_context(|| format!("Cannot read '{}'", full.display()))?;
            let lines: Vec<&str> = raw.lines().collect();
            let start = call.arguments["start_line"]
                .as_u64()
                .map(|v| v.saturating_sub(1) as usize)
                .unwrap_or(0);
            let end = call.arguments["end_line"]
                .as_u64()
                .map(|v| (v as usize).min(lines.len()))
                .unwrap_or_else(|| lines.len().min(start + 400));

            let mut buf = String::new();
            for (idx, line) in lines
                .iter()
                .enumerate()
                .skip(start)
                .take(end.saturating_sub(start))
            {
                buf.push_str(&format!("{:>5} | {}\n", idx + 1, line));
            }
            if end < lines.len() {
                buf.push_str(&format!(
                    "... ({} more lines; pass start_line/end_line to read further)\n",
                    lines.len() - end
                ));
            }
            Ok(ToolOutcome {
                ok: true,
                output: buf,
                diff: None,
            })
        }
        "write_file" => {
            let rel = call.arguments["path"]
                .as_str()
                .context("Missing 'path' argument")?;
            let content = call.arguments["content"]
                .as_str()
                .context("Missing 'content' argument")?;
            let full = resolve_workspace_path(workspace, rel)?;
            let old = fs::read_to_string(&full).unwrap_or_default();
            if let Some(parent) = full.parent() {
                fs::create_dir_all(parent)?;
            }
            fs::write(&full, content)?;
            let diff = unified_diff(rel, &old, content);
            Ok(ToolOutcome {
                ok: true,
                output: format!("Wrote {} bytes to {}", content.len(), rel),
                diff: Some(diff),
            })
        }
        "apply_patch" => {
            let rel = call.arguments["path"]
                .as_str()
                .context("Missing 'path' argument")?;
            let old_text = call.arguments["old_text"]
                .as_str()
                .context("Missing 'old_text' argument")?;
            let new_text = call.arguments["new_text"]
                .as_str()
                .context("Missing 'new_text' argument")?;
            let full = resolve_workspace_path(workspace, rel)?;
            let current = fs::read_to_string(&full)
                .with_context(|| format!("Cannot read '{}'", full.display()))?;
            if !current.contains(old_text) {
                anyhow::bail!("old_text was not found in '{}'", rel);
            }
            let updated = current.replacen(old_text, new_text, 1);
            fs::write(&full, &updated)?;
            let diff = unified_diff(rel, &current, &updated);
            Ok(ToolOutcome {
                ok: true,
                output: format!("Patched {}", rel),
                diff: Some(diff),
            })
        }
        "list_files" => {
            let rel = call.arguments["path"].as_str().unwrap_or(".");
            let max_depth = call.arguments["max_depth"].as_u64().unwrap_or(4) as usize;
            let root = resolve_workspace_path(workspace, rel)?;
            let mut entries = Vec::new();
            for entry in WalkDir::new(&root)
                .max_depth(max_depth)
                .into_iter()
                .filter_entry(|e| {
                    let name = e.file_name().to_string_lossy();
                    !matches!(
                        name.as_ref(),
                        ".git" | "target" | "node_modules" | "build" | ".gradle"
                    )
                })
                .flatten()
            {
                if entry.file_type().is_file() {
                    if let Ok(stripped) = entry.path().strip_prefix(workspace) {
                        entries.push(stripped.display().to_string());
                    }
                }
                if entries.len() >= 250 {
                    entries.push("... [truncated at 250 files]".into());
                    break;
                }
            }
            entries.sort();
            Ok(ToolOutcome {
                ok: true,
                output: entries.join("\n"),
                diff: None,
            })
        }
        "grep_search" => {
            let pattern = call.arguments["pattern"]
                .as_str()
                .context("Missing 'pattern' argument")?;
            let rel = call.arguments["path"].as_str().unwrap_or(".");
            let root = resolve_workspace_path(workspace, rel)?;
            let mut matches = Vec::new();
            for entry in WalkDir::new(&root)
                .into_iter()
                .filter_entry(|e| {
                    let name = e.file_name().to_string_lossy();
                    !matches!(
                        name.as_ref(),
                        ".git" | "target" | "node_modules" | "build" | ".gradle"
                    )
                })
                .flatten()
            {
                if !entry.file_type().is_file() {
                    continue;
                }
                if let Ok(meta) = entry.metadata() {
                    if meta.len() > 1_000_000 {
                        continue;
                    }
                }
                if let Ok(content) = fs::read_to_string(entry.path()) {
                    for (idx, line) in content.lines().enumerate() {
                        if line.contains(pattern) {
                            let rel_path = entry
                                .path()
                                .strip_prefix(workspace)
                                .unwrap_or(entry.path());
                            matches.push(format!(
                                "{}:{}: {}",
                                rel_path.display(),
                                idx + 1,
                                line.trim()
                            ));
                            if matches.len() >= 100 {
                                matches.push("... [truncated at 100 matches]".into());
                                return Ok(ToolOutcome {
                                    ok: true,
                                    output: matches.join("\n"),
                                    diff: None,
                                });
                            }
                        }
                    }
                }
            }
            let out = if matches.is_empty() {
                format!("No matches found for '{}'", pattern)
            } else {
                matches.join("\n")
            };
            Ok(ToolOutcome {
                ok: true,
                output: out,
                diff: None,
            })
        }
        "run_shell" => {
            let cmd = call.arguments["command"]
                .as_str()
                .context("Missing 'command' argument")?;
            let fut = async {
                #[cfg(windows)]
                {
                    match Command::new("powershell")
                        .args(["-NoProfile", "-NonInteractive", "-Command", cmd])
                        .current_dir(workspace)
                        .output()
                        .await
                    {
                        Ok(out) => Ok(out),
                        Err(_) => {
                            Command::new("cmd")
                                .args(["/C", cmd])
                                .current_dir(workspace)
                                .output()
                                .await
                        }
                    }
                }
                #[cfg(not(windows))]
                {
                    let proot_bin = std::env::var("NIMBUS_PROOT_BIN").ok();
                    let alpine_root = std::env::var("NIMBUS_ALPINE_ROOTFS").ok();
                    if let (Some(proot), Some(rootfs)) = (proot_bin, alpine_root) {
                        if Path::new(&proot).exists() && Path::new(&rootfs).join("bin/sh").exists() {
                            let mut c = Command::new(&proot);
                            c.env("PROOT_NO_SECCOMP", "1");
                            if let Ok(loader) = std::env::var("NIMBUS_PROOT_LOADER") {
                                if Path::new(&loader).exists() {
                                    c.env("PROOT_LOADER", loader);
                                }
                            }
                            if let Ok(tmp) = std::env::var("NIMBUS_PROOT_TMP") {
                                c.env("PROOT_TMP_DIR", tmp);
                            }
                            c.args([
                                "--link2symlink",
                                "-0",
                                "-r",
                                &rootfs,
                                "-w",
                                "/workspace",
                                "-b",
                                "/dev",
                                "-b",
                                "/proc",
                                "-b",
                                "/sys",
                                "-b",
                                &format!("{}:/workspace", workspace.display()),
                                "/usr/bin/env",
                                "-i",
                                "HOME=/root",
                                "TERM=xterm-256color",
                                "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                                "/bin/sh",
                                "-lc",
                                cmd,
                            ]);
                            c.output().await
                        } else {
                            match Command::new("/system/bin/sh")
                                .arg("-c")
                                .arg(cmd)
                                .current_dir(workspace)
                                .output()
                                .await
                            {
                                Ok(out) => Ok(out),
                                Err(_) => {
                                    Command::new("sh")
                                        .arg("-c")
                                        .arg(cmd)
                                        .current_dir(workspace)
                                        .output()
                                        .await
                                }
                            }
                        }
                    } else {
                        match Command::new("bash")
                            .arg("-lc")
                            .arg(cmd)
                            .current_dir(workspace)
                            .output()
                            .await
                        {
                            Ok(out) => Ok(out),
                            Err(_) => {
                                Command::new("sh")
                                    .arg("-c")
                                    .arg(cmd)
                                    .current_dir(workspace)
                                    .output()
                                    .await
                            }
                        }
                    }
                }
            };
            let output = tokio::time::timeout(Duration::from_secs(shell_timeout_secs), fut)
                .await
                .context("Shell command timed out")??;
            let stdout = String::from_utf8_lossy(&output.stdout);
            let stderr = String::from_utf8_lossy(&output.stderr);
            let mut combined = format!(
                "exit_code: {}\n",
                output.status.code().unwrap_or(-1)
            );
            if !stdout.is_empty() {
                combined.push_str(&format!("stdout:\n{}\n", stdout));
            }
            if !stderr.is_empty() {
                combined.push_str(&format!("stderr:\n{}\n", stderr));
            }
            if combined.len() > 12_000 {
                let mut end = 12_000;
                while end > 0 && !combined.is_char_boundary(end) {
                    end -= 1;
                }
                combined.truncate(end);
                combined.push_str("\n... [output truncated]");
            }
            Ok(ToolOutcome {
                ok: output.status.success(),
                output: combined,
                diff: None,
            })
        }
        other => anyhow::bail!("Unknown tool '{}'", other),
    }
}
