use crate::config::{ProviderConfig, ProviderKind};
use crate::tools::{ToolCall, ToolDefinition};
use anyhow::{anyhow, Context, Result};
use futures_util::StreamExt;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::BTreeMap;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "role", rename_all = "lowercase")]
pub enum ChatMessage {
    System {
        content: String,
    },
    User {
        content: String,
    },
    Assistant {
        #[serde(default)]
        content: String,
        #[serde(default)]
        thinking: Option<String>,
        #[serde(default)]
        tool_calls: Vec<ToolCall>,
    },
    Tool {
        tool_call_id: String,
        name: String,
        content: String,
    },
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct TokenUsage {
    pub input_tokens: u64,
    pub output_tokens: u64,
}

#[derive(Debug, Clone)]
pub enum StreamDelta {
    Thinking(String),
    Text(String),
}

#[derive(Debug, Clone)]
pub struct AssistantTurn {
    pub content: String,
    pub thinking: Option<String>,
    pub tool_calls: Vec<ToolCall>,
    pub usage: Option<TokenUsage>,
}

pub async fn stream_turn<FDelta>(
    client: &Client,
    provider: &ProviderConfig,
    model: &str,
    messages: &[ChatMessage],
    tools: &[ToolDefinition],
    on_delta: FDelta,
) -> Result<AssistantTurn>
where
    FDelta: FnMut(StreamDelta),
{
    match provider.kind {
        ProviderKind::OpenAi => {
            stream_openai(client, provider, model, messages, tools, on_delta).await
        }
        ProviderKind::Gemini => {
            stream_gemini(client, provider, model, messages, tools, on_delta).await
        }
        ProviderKind::Anthropic => {
            stream_anthropic(client, provider, model, messages, tools, on_delta).await
        }
    }
}

/// Incremental UTF-8 safe SSE line parser that buffers raw bytes until `\n`
/// so multi-byte UTF-8 characters split across TCP chunks never corrupt.
async fn consume_sse<F>(resp: reqwest::Response, mut on_data: F) -> Result<()>
where
    F: FnMut(&str),
{
    let mut stream = resp.bytes_stream();
    let mut buf: Vec<u8> = Vec::with_capacity(4096);

    while let Some(chunk) = stream.next().await {
        let bytes = chunk.context("Error reading SSE stream chunk")?;
        buf.extend_from_slice(&bytes);

        let mut start = 0usize;
        while let Some(rel) = buf[start..].iter().position(|&b| b == b'\n') {
            let end = start + rel;
            let slice = if end > start && buf[end - 1] == b'\r' {
                &buf[start..end - 1]
            } else {
                &buf[start..end]
            };
            let line = String::from_utf8_lossy(slice);
            if let Some(data) = line.strip_prefix("data:") {
                let payload = data.trim();
                if !payload.is_empty() && payload != "[DONE]" {
                    on_data(payload);
                }
            }
            start = end + 1;
        }
        if start > 0 {
            buf.drain(..start);
        }
    }

    if !buf.is_empty() {
        let trailing = String::from_utf8_lossy(&buf);
        if let Some(data) = trailing.trim().strip_prefix("data:") {
            let payload = data.trim();
            if !payload.is_empty() && payload != "[DONE]" {
                on_data(payload);
            }
        }
    }
    Ok(())
}

/// Splits streaming `<think>...</think>` blocks emitted inside `delta.content`
/// into live `StreamDelta::Thinking` and `StreamDelta::Text` chunks.
#[derive(Default)]
struct ThinkTagSplitter {
    in_think: bool,
    pending: String,
}

impl ThinkTagSplitter {
    fn push<F: FnMut(StreamDelta)>(&mut self, chunk: &str, thinking_acc: &mut String, text_acc: &mut String, on_delta: &mut F) {
        self.pending.push_str(chunk);
        loop {
            if self.in_think {
                if let Some(end) = self.pending.find("</think>") {
                    let thought = self.pending[..end].to_string();
                    self.pending.drain(..end + 8);
                    self.in_think = false;
                    if !thought.is_empty() {
                        thinking_acc.push_str(&thought);
                        on_delta(StreamDelta::Thinking(thought));
                    }
                    continue;
                }
                let safe = self.pending.len().saturating_sub(7);
                if safe > 0 {
                    let mut cut = safe;
                    while cut > 0 && !self.pending.is_char_boundary(cut) {
                        cut -= 1;
                    }
                    if cut > 0 {
                        let thought = self.pending[..cut].to_string();
                        self.pending.drain(..cut);
                        thinking_acc.push_str(&thought);
                        on_delta(StreamDelta::Thinking(thought));
                    }
                }
                break;
            } else {
                if let Some(start) = self.pending.find("<think>") {
                    let text = self.pending[..start].to_string();
                    self.pending.drain(..start + 7);
                    self.in_think = true;
                    if !text.is_empty() {
                        text_acc.push_str(&text);
                        on_delta(StreamDelta::Text(text));
                    }
                    continue;
                }
                let safe = self.pending.len().saturating_sub(6);
                if safe > 0 {
                    let mut cut = safe;
                    while cut > 0 && !self.pending.is_char_boundary(cut) {
                        cut -= 1;
                    }
                    if cut > 0 {
                        let text = self.pending[..cut].to_string();
                        self.pending.drain(..cut);
                        text_acc.push_str(&text);
                        on_delta(StreamDelta::Text(text));
                    }
                }
                break;
            }
        }
    }

    fn flush<F: FnMut(StreamDelta)>(&mut self, thinking_acc: &mut String, text_acc: &mut String, on_delta: &mut F) {
        if self.pending.is_empty() {
            return;
        }
        let rest = std::mem::take(&mut self.pending);
        if self.in_think {
            thinking_acc.push_str(&rest);
            on_delta(StreamDelta::Thinking(rest));
        } else {
            text_acc.push_str(&rest);
            on_delta(StreamDelta::Text(rest));
        }
    }
}

async fn stream_openai<FDelta>(
    client: &Client,
    provider: &ProviderConfig,
    model: &str,
    messages: &[ChatMessage],
    tools: &[ToolDefinition],
    mut on_delta: FDelta,
) -> Result<AssistantTurn>
where
    FDelta: FnMut(StreamDelta),
{
    let api_key = provider.resolve_api_key().ok_or_else(|| {
        anyhow!(
            "Missing API key for provider (env: {:?})",
            provider.api_key_env
        )
    })?;

    let mut api_messages = Vec::new();
    for msg in messages {
        match msg {
            ChatMessage::System { content } => {
                api_messages.push(json!({ "role": "system", "content": content }));
            }
            ChatMessage::User { content } => {
                api_messages.push(json!({ "role": "user", "content": content }));
            }
            ChatMessage::Assistant {
                content,
                tool_calls,
                ..
            } => {
                let mut obj = json!({ "role": "assistant", "content": content });
                if !tool_calls.is_empty() {
                    let tcs: Vec<Value> = tool_calls
                        .iter()
                        .map(|tc| {
                            json!({
                                "id": tc.id,
                                "type": "function",
                                "function": {
                                    "name": tc.name,
                                    "arguments": tc.arguments.to_string(),
                                }
                            })
                        })
                        .collect();
                    obj["tool_calls"] = Value::Array(tcs);
                }
                api_messages.push(obj);
            }
            ChatMessage::Tool {
                tool_call_id,
                content,
                ..
            } => {
                api_messages.push(json!({
                    "role": "tool",
                    "tool_call_id": tool_call_id,
                    "content": content,
                }));
            }
        }
    }

    let api_tools: Vec<Value> = tools
        .iter()
        .map(|t| {
            json!({
                "type": "function",
                "function": {
                    "name": t.name,
                    "description": t.description,
                    "parameters": t.parameters,
                }
            })
        })
        .collect();

    let url = format!("{}/chat/completions", provider.base_url.trim_end_matches('/'));
    let mut body = json!({
        "model": model,
        "messages": api_messages,
        "tools": api_tools,
        "tool_choice": "auto",
        "stream": true,
        "stream_options": { "include_usage": true },
    });

    let send_req = |payload: &Value| {
        let mut req = client.post(&url).bearer_auth(&api_key).json(payload);
        if provider.base_url.contains("openrouter.ai") {
            req = req
                .header("HTTP-Referer", "https://github.com/AltSquad/Nimbus")
                .header("X-Title", "Nimbus CLI");
        }
        req.send()
    };

    let mut resp = send_req(&body)
        .await
        .with_context(|| format!("HTTP request failed to {url}"))?;

    if matches!(resp.status().as_u16(), 400 | 422) {
        if let Some(map) = body.as_object_mut() {
            map.remove("stream_options");
        }
        resp = send_req(&body)
            .await
            .with_context(|| format!("HTTP retry failed to {url}"))?;
    }

    let status = resp.status();
    if !status.is_success() {
        let text = resp.text().await.unwrap_or_default();
        anyhow::bail!("OpenAI-compatible API error ({status}): {text}");
    }

    let mut content = String::new();
    let mut thinking = String::new();
    let mut usage: Option<TokenUsage> = None;
    let mut splitter = ThinkTagSplitter::default();
    // index -> (id, name, raw_args)
    let mut partial_calls: BTreeMap<usize, (String, String, String)> = BTreeMap::new();

    consume_sse(resp, |payload| {
        let Ok(parsed) = serde_json::from_str::<Value>(payload) else {
            return;
        };
        if let Some(u) = parsed.get("usage").filter(|v| !v.is_null()) {
            usage = Some(TokenUsage {
                input_tokens: u["prompt_tokens"].as_u64().unwrap_or(0),
                output_tokens: u["completion_tokens"].as_u64().unwrap_or(0),
            });
        }
        let delta = &parsed["choices"][0]["delta"];
        if delta.is_null() {
            return;
        }
        if let Some(r) = delta["reasoning_content"]
            .as_str()
            .or_else(|| delta["reasoning"].as_str())
        {
            if !r.is_empty() {
                thinking.push_str(r);
                on_delta(StreamDelta::Thinking(r.to_string()));
            }
        }
        if let Some(c) = delta["content"].as_str() {
            if !c.is_empty() {
                splitter.push(c, &mut thinking, &mut content, &mut on_delta);
            }
        }
        if let Some(tcs) = delta["tool_calls"].as_array() {
            for tc in tcs {
                let idx = tc["index"].as_u64().unwrap_or(0) as usize;
                let entry = partial_calls
                    .entry(idx)
                    .or_insert_with(|| (String::new(), String::new(), String::new()));
                if let Some(id) = tc["id"].as_str() {
                    if !id.is_empty() {
                        entry.0 = id.to_string();
                    }
                }
                if let Some(name) = tc["function"]["name"].as_str() {
                    entry.1.push_str(name);
                }
                if let Some(args) = tc["function"]["arguments"].as_str() {
                    entry.2.push_str(args);
                }
            }
        }
    })
    .await?;
    splitter.flush(&mut thinking, &mut content, &mut on_delta);

    let tool_calls: Vec<ToolCall> = partial_calls
        .into_values()
        .filter(|(_, name, _)| !name.is_empty())
        .map(|(id, name, args_raw)| {
            let call_id = if id.is_empty() {
                Uuid::new_v4().to_string()
            } else {
                id
            };
            let arguments: Value =
                serde_json::from_str(&args_raw).unwrap_or_else(|_| json!({}));
            ToolCall {
                id: call_id,
                name,
                arguments,
            }
        })
        .collect();

    Ok(AssistantTurn {
        content,
        thinking: if thinking.is_empty() {
            None
        } else {
            Some(thinking)
        },
        tool_calls,
        usage,
    })
}

async fn stream_gemini<FDelta>(
    client: &Client,
    provider: &ProviderConfig,
    model: &str,
    messages: &[ChatMessage],
    tools: &[ToolDefinition],
    mut on_delta: FDelta,
) -> Result<AssistantTurn>
where
    FDelta: FnMut(StreamDelta),
{
    let api_key = provider.resolve_api_key().ok_or_else(|| {
        anyhow!(
            "Missing GEMINI_API_KEY for Gemini provider (env: {:?})",
            provider.api_key_env
        )
    })?;

    let mut system_parts = Vec::new();
    let mut contents = Vec::new();

    for msg in messages {
        match msg {
            ChatMessage::System { content } => {
                system_parts.push(json!({ "text": content }));
            }
            ChatMessage::User { content } => {
                contents.push(json!({
                    "role": "user",
                    "parts": [{ "text": content }]
                }));
            }
            ChatMessage::Assistant {
                content,
                tool_calls,
                ..
            } => {
                let mut parts = Vec::new();
                if !content.is_empty() {
                    parts.push(json!({ "text": content }));
                }
                for tc in tool_calls {
                    parts.push(json!({
                        "functionCall": {
                            "name": tc.name,
                            "args": tc.arguments,
                        }
                    }));
                }
                if !parts.is_empty() {
                    contents.push(json!({ "role": "model", "parts": parts }));
                }
            }
            ChatMessage::Tool { name, content, .. } => {
                contents.push(json!({
                    "role": "user",
                    "parts": [{
                        "functionResponse": {
                            "name": name,
                            "response": { "output": content }
                        }
                    }]
                }));
            }
        }
    }

    let declarations: Vec<Value> = tools
        .iter()
        .map(|t| {
            json!({
                "name": t.name,
                "description": t.description,
                "parameters": t.parameters,
            })
        })
        .collect();

    let mut body = json!({
        "contents": contents,
        "tools": [{ "functionDeclarations": declarations }],
    });
    if !system_parts.is_empty() {
        body["systemInstruction"] = json!({ "parts": system_parts });
    }

    let url = format!(
        "{}/models/{}:streamGenerateContent?alt=sse&key={}",
        provider.base_url.trim_end_matches('/'),
        model,
        api_key
    );

    let resp = client
        .post(&url)
        .json(&body)
        .send()
        .await
        .context("Gemini API stream request failed")?;
    let status = resp.status();
    if !status.is_success() {
        let text = resp.text().await.unwrap_or_default();
        anyhow::bail!("Gemini API error ({status}): {text}");
    }

    let mut content = String::new();
    let mut thinking = String::new();
    let mut tool_calls = Vec::new();
    let mut usage: Option<TokenUsage> = None;

    consume_sse(resp, |payload| {
        let Ok(parsed) = serde_json::from_str::<Value>(payload) else {
            return;
        };
        if let Some(u) = parsed.get("usageMetadata") {
            usage = Some(TokenUsage {
                input_tokens: u["promptTokenCount"].as_u64().unwrap_or(0),
                output_tokens: u["candidatesTokenCount"].as_u64().unwrap_or(0),
            });
        }
        if let Some(parts) = parsed["candidates"][0]["content"]["parts"].as_array() {
            for part in parts {
                if part["thought"].as_bool().unwrap_or(false) {
                    if let Some(t) = part["text"].as_str() {
                        if !t.is_empty() {
                            thinking.push_str(t);
                            on_delta(StreamDelta::Thinking(t.to_string()));
                        }
                    }
                } else if let Some(t) = part["text"].as_str() {
                    if !t.is_empty() {
                        content.push_str(t);
                        on_delta(StreamDelta::Text(t.to_string()));
                    }
                } else if let Some(fc) = part.get("functionCall") {
                    let name = fc["name"].as_str().unwrap_or_default().to_string();
                    let arguments = fc.get("args").cloned().unwrap_or_else(|| json!({}));
                    tool_calls.push(ToolCall {
                        id: Uuid::new_v4().to_string(),
                        name,
                        arguments,
                    });
                }
            }
        }
    })
    .await?;

    Ok(AssistantTurn {
        content,
        thinking: if thinking.is_empty() {
            None
        } else {
            Some(thinking)
        },
        tool_calls,
        usage,
    })
}

async fn stream_anthropic<FDelta>(
    client: &Client,
    provider: &ProviderConfig,
    model: &str,
    messages: &[ChatMessage],
    tools: &[ToolDefinition],
    mut on_delta: FDelta,
) -> Result<AssistantTurn>
where
    FDelta: FnMut(StreamDelta),
{
    let api_key = provider.resolve_api_key().ok_or_else(|| {
        anyhow!(
            "Missing ANTHROPIC_API_KEY for Anthropic provider (env: {:?})",
            provider.api_key_env
        )
    })?;

    let mut system_prompt = String::new();
    let mut api_messages = Vec::new();

    for msg in messages {
        match msg {
            ChatMessage::System { content } => {
                if !system_prompt.is_empty() {
                    system_prompt.push('\n');
                }
                system_prompt.push_str(content);
            }
            ChatMessage::User { content } => {
                api_messages.push(json!({ "role": "user", "content": content }));
            }
            ChatMessage::Assistant {
                content,
                tool_calls,
                ..
            } => {
                let mut blocks = Vec::new();
                if !content.is_empty() {
                    blocks.push(json!({ "type": "text", "text": content }));
                }
                for tc in tool_calls {
                    blocks.push(json!({
                        "type": "tool_use",
                        "id": tc.id,
                        "name": tc.name,
                        "input": tc.arguments,
                    }));
                }
                api_messages.push(json!({ "role": "assistant", "content": blocks }));
            }
            ChatMessage::Tool {
                tool_call_id,
                content,
                ..
            } => {
                api_messages.push(json!({
                    "role": "user",
                    "content": [{
                        "type": "tool_result",
                        "tool_use_id": tool_call_id,
                        "content": content,
                    }]
                }));
            }
        }
    }

    let api_tools: Vec<Value> = tools
        .iter()
        .map(|t| {
            json!({
                "name": t.name,
                "description": t.description,
                "input_schema": t.parameters,
            })
        })
        .collect();

    let url = format!("{}/messages", provider.base_url.trim_end_matches('/'));
    let body = json!({
        "model": model,
        "max_tokens": 8192,
        "system": system_prompt,
        "messages": api_messages,
        "tools": api_tools,
        "stream": true,
    });

    let resp = client
        .post(&url)
        .header("x-api-key", &api_key)
        .header("anthropic-version", "2023-06-01")
        .json(&body)
        .send()
        .await
        .with_context(|| format!("Anthropic API stream failed to {url}"))?;

    let status = resp.status();
    if !status.is_success() {
        let text = resp.text().await.unwrap_or_default();
        anyhow::bail!("Anthropic API error ({status}): {text}");
    }

    let mut content = String::new();
    let mut thinking = String::new();
    let mut input_tokens = 0u64;
    let mut output_tokens = 0u64;
    // block index -> (id, name, raw_json)
    let mut partial_tools: BTreeMap<usize, (String, String, String)> = BTreeMap::new();

    consume_sse(resp, |payload| {
        let Ok(parsed) = serde_json::from_str::<Value>(payload) else {
            return;
        };
        match parsed["type"].as_str().unwrap_or_default() {
            "message_start" => {
                input_tokens = parsed["message"]["usage"]["input_tokens"]
                    .as_u64()
                    .unwrap_or(0);
            }
            "message_delta" => {
                if let Some(o) = parsed["usage"]["output_tokens"].as_u64() {
                    output_tokens = o;
                }
            }
            "content_block_start" => {
                let idx = parsed["index"].as_u64().unwrap_or(0) as usize;
                let cb = &parsed["content_block"];
                if cb["type"].as_str() == Some("tool_use") {
                    let id = cb["id"]
                        .as_str()
                        .map(|s| s.to_string())
                        .unwrap_or_else(|| Uuid::new_v4().to_string());
                    let name = cb["name"].as_str().unwrap_or_default().to_string();
                    partial_tools.insert(idx, (id, name, String::new()));
                }
            }
            "content_block_delta" => {
                let idx = parsed["index"].as_u64().unwrap_or(0) as usize;
                let delta = &parsed["delta"];
                match delta["type"].as_str().unwrap_or_default() {
                    "text_delta" => {
                        if let Some(t) = delta["text"].as_str() {
                            if !t.is_empty() {
                                content.push_str(t);
                                on_delta(StreamDelta::Text(t.to_string()));
                            }
                        }
                    }
                    "thinking_delta" => {
                        if let Some(t) = delta["thinking"].as_str() {
                            if !t.is_empty() {
                                thinking.push_str(t);
                                on_delta(StreamDelta::Thinking(t.to_string()));
                            }
                        }
                    }
                    "input_json_delta" => {
                        if let Some(j) = delta["partial_json"].as_str() {
                            if let Some(entry) = partial_tools.get_mut(&idx) {
                                entry.2.push_str(j);
                            }
                        }
                    }
                    _ => {}
                }
            }
            _ => {}
        }
    })
    .await?;

    let tool_calls: Vec<ToolCall> = partial_tools
        .into_values()
        .filter(|(_, name, _)| !name.is_empty())
        .map(|(id, name, raw)| {
            let arguments = serde_json::from_str(&raw).unwrap_or_else(|_| json!({}));
            ToolCall {
                id,
                name,
                arguments,
            }
        })
        .collect();

    Ok(AssistantTurn {
        content,
        thinking: if thinking.is_empty() {
            None
        } else {
            Some(thinking)
        },
        tool_calls,
        usage: Some(TokenUsage {
            input_tokens,
            output_tokens,
        }),
    })
}
