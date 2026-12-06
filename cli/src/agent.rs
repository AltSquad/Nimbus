use crate::config::{data_dir, resolve_workspace_path, ApprovalMode, NimbusConfig};
use crate::providers::{stream_turn, ChatMessage, StreamDelta, TokenUsage};
use crate::tools::{
    builtin_tools, execute_tool, needs_approval, preview_tool_call, unified_diff, ToolCall,
    ToolOutcome,
};
use anyhow::{Context, Result};
use chrono::{DateTime, Utc};
use reqwest::Client;
use serde::{Deserialize, Serialize};
use std::fs;
use std::future::Future;
use std::path::PathBuf;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FileCheckpoint {
    pub path: String,
    /// `None` means the file did not exist before the edit (undo deletes it).
    pub previous_content: Option<String>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Session {
    pub id: String,
    pub title: String,
    pub workspace: PathBuf,
    pub provider: String,
    pub model: String,
    pub approval_mode: ApprovalMode,
    pub created_at: DateTime<Utc>,
    pub updated_at: DateTime<Utc>,
    pub messages: Vec<ChatMessage>,
    #[serde(default)]
    pub checkpoints: Vec<FileCheckpoint>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum AgentEvent {
    ThinkingDelta {
        delta: String,
    },
    TextDelta {
        delta: String,
    },
    AssistantMessageEnd {
        #[serde(skip_serializing_if = "Option::is_none")]
        usage: Option<TokenUsage>,
    },
    ApprovalRequired {
        tool_call_id: String,
        tool_name: String,
        arguments: serde_json::Value,
        #[serde(skip_serializing_if = "Option::is_none")]
        preview: Option<String>,
    },
    ToolStarted {
        tool_call_id: String,
        tool_name: String,
        arguments: serde_json::Value,
    },
    ToolFinished {
        tool_call_id: String,
        tool_name: String,
        outcome: ToolOutcome,
    },
    TurnComplete {
        session_id: String,
        steps: usize,
    },
    Error {
        message: String,
    },
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UndoResult {
    pub path: String,
    pub action: String,
    pub diff: String,
}

impl Session {
    pub fn new(
        workspace: PathBuf,
        provider: String,
        model: String,
        approval_mode: ApprovalMode,
    ) -> Self {
        let now = Utc::now();
        let system_prompt = format!(
            "You are Nimbus, a fast, precise coding agent running inside workspace '{}'. \
             Inspect files before editing, prefer minimal targeted patches with apply_patch, \
             and verify changes with run_shell when appropriate. Be concise and direct.",
            workspace.display()
        );
        Self {
            id: Uuid::new_v4().to_string(),
            title: "New session".into(),
            workspace,
            provider,
            model,
            approval_mode,
            created_at: now,
            updated_at: now,
            messages: vec![ChatMessage::System {
                content: system_prompt,
            }],
            checkpoints: Vec::new(),
        }
    }

    pub fn sessions_dir() -> PathBuf {
        data_dir().join("sessions")
    }

    pub fn save(&self) -> Result<()> {
        let dir = Self::sessions_dir();
        fs::create_dir_all(&dir)?;
        let path = dir.join(format!("{}.json", self.id));
        let json = serde_json::to_string_pretty(self)?;
        fs::write(path, json)?;
        Ok(())
    }

    pub fn load_all() -> Vec<Session> {
        let dir = Self::sessions_dir();
        let Ok(entries) = fs::read_dir(dir) else {
            return Vec::new();
        };
        let mut sessions = Vec::new();
        for entry in entries.flatten() {
            if entry.path().extension().and_then(|e| e.to_str()) != Some("json") {
                continue;
            }
            if let Ok(raw) = fs::read_to_string(entry.path()) {
                if let Ok(s) = serde_json::from_str::<Session>(&raw) {
                    sessions.push(s);
                }
            }
        }
        sessions.sort_by(|a, b| b.updated_at.cmp(&a.updated_at));
        sessions
    }

    pub fn record_checkpoint_before_edit(&mut self, call: &ToolCall) {
        if !matches!(call.name.as_str(), "write_file" | "apply_patch") {
            return;
        }
        let Some(rel) = call.arguments.get("path").and_then(|v| v.as_str()) else {
            return;
        };
        let Ok(full) = resolve_workspace_path(&self.workspace, rel) else {
            return;
        };
        let previous_content = if full.exists() {
            fs::read_to_string(&full).ok()
        } else {
            None
        };
        self.checkpoints.push(FileCheckpoint {
            path: rel.to_string(),
            previous_content,
            created_at: Utc::now(),
        });
        if self.checkpoints.len() > 50 {
            self.checkpoints.remove(0);
        }
    }

    pub fn undo_last_edit(&mut self) -> Result<UndoResult> {
        let cp = self
            .checkpoints
            .pop()
            .context("No file edits to undo in this session")?;
        let full = resolve_workspace_path(&self.workspace, &cp.path)?;
        let current = fs::read_to_string(&full).unwrap_or_default();
        let (action, diff) = match cp.previous_content {
            Some(prev) => {
                fs::write(&full, &prev)?;
                (
                    format!("Restored {}", cp.path),
                    unified_diff(&cp.path, &current, &prev),
                )
            }
            None => {
                if full.exists() {
                    fs::remove_file(&full)?;
                }
                (
                    format!("Removed newly created file {}", cp.path),
                    unified_diff(&cp.path, &current, ""),
                )
            }
        };
        self.updated_at = Utc::now();
        let _ = self.save();
        Ok(UndoResult {
            path: cp.path,
            action,
            diff,
        })
    }
}

pub async fn run_agent_turn<FEmit, FApprove, FutApprove>(
    client: &Client,
    config: &NimbusConfig,
    session: &mut Session,
    user_prompt: String,
    mut on_event: FEmit,
    mut on_approve: FApprove,
) -> Result<()>
where
    FEmit: FnMut(AgentEvent),
    FApprove: FnMut(&ToolCall, Option<String>) -> FutApprove,
    FutApprove: Future<Output = bool>,
{
    if session.title == "New session" {
        let snippet: String = user_prompt.chars().take(48).collect();
        session.title = snippet.trim().to_string();
    }

    session.messages.push(ChatMessage::User {
        content: user_prompt,
    });
    session.updated_at = Utc::now();

    let tools = builtin_tools();
    let provider_cfg = config.get_provider(&session.provider)?.clone();

    let mut steps = 0usize;
    while steps < config.max_steps {
        steps += 1;
        let turn = match stream_turn(
            client,
            &provider_cfg,
            &session.model,
            &session.messages,
            &tools,
            |delta| match delta {
                StreamDelta::Thinking(d) => on_event(AgentEvent::ThinkingDelta { delta: d }),
                StreamDelta::Text(d) => on_event(AgentEvent::TextDelta { delta: d }),
            },
        )
        .await
        {
            Ok(t) => t,
            Err(err) => {
                on_event(AgentEvent::Error {
                    message: err.to_string(),
                });
                let _ = session.save();
                return Err(err);
            }
        };

        on_event(AgentEvent::AssistantMessageEnd {
            usage: turn.usage.clone(),
        });

        session.messages.push(ChatMessage::Assistant {
            content: turn.content.clone(),
            thinking: turn.thinking.clone(),
            tool_calls: turn.tool_calls.clone(),
        });

        if turn.tool_calls.is_empty() {
            break;
        }

        for call in &turn.tool_calls {
            let preview = preview_tool_call(&session.workspace, call);
            let approved = if needs_approval(&call.name, session.approval_mode) {
                on_event(AgentEvent::ApprovalRequired {
                    tool_call_id: call.id.clone(),
                    tool_name: call.name.clone(),
                    arguments: call.arguments.clone(),
                    preview: preview.clone(),
                });
                on_approve(call, preview).await
            } else {
                true
            };

            let outcome = if approved {
                session.record_checkpoint_before_edit(call);
                on_event(AgentEvent::ToolStarted {
                    tool_call_id: call.id.clone(),
                    tool_name: call.name.clone(),
                    arguments: call.arguments.clone(),
                });
                execute_tool(&session.workspace, call, config.shell_timeout_secs).await
            } else {
                ToolOutcome {
                    ok: false,
                    output: "Action denied by user.".into(),
                    diff: None,
                }
            };

            on_event(AgentEvent::ToolFinished {
                tool_call_id: call.id.clone(),
                tool_name: call.name.clone(),
                outcome: outcome.clone(),
            });

            session.messages.push(ChatMessage::Tool {
                tool_call_id: call.id.clone(),
                name: call.name.clone(),
                content: outcome.output,
            });
        }
    }

    session.updated_at = Utc::now();
    let _ = session.save();
    on_event(AgentEvent::TurnComplete {
        session_id: session.id.clone(),
        steps,
    });
    Ok(())
}
