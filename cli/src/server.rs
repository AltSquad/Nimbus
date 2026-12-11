use crate::agent::{run_agent_turn, AgentEvent, Session};
use crate::cli::build_http_client;
use crate::config::{ApprovalMode, NimbusConfig};
use anyhow::Result;
use axum::{
    extract::{
        ws::{Message, WebSocket, WebSocketUpgrade},
        Path, Query, State,
    },
    http::{HeaderMap, StatusCode},
    response::IntoResponse,
    routing::{get, post},
    Json, Router,
};
use futures_util::{SinkExt, StreamExt};
use reqwest::Client;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::Arc;
use tokio::process::Command;
use tokio::sync::{mpsc, oneshot, Mutex, RwLock};
use tower_http::cors::{Any, CorsLayer};
use walkdir::WalkDir;

#[derive(Clone)]
struct AppState {
    config: Arc<RwLock<NimbusConfig>>,
    http_client: Client,
    workspace: PathBuf,
    auth_token: Option<String>,
    sessions: Arc<RwLock<HashMap<String, Session>>>,
    pending_approvals: Arc<Mutex<HashMap<String, oneshot::Sender<bool>>>>,
}

#[derive(Deserialize)]
struct AuthQuery {
    token: Option<String>,
}

#[derive(Serialize)]
struct HealthResponse {
    name: &'static str,
    version: &'static str,
    workspace: String,
    default_provider: String,
    sessions_count: usize,
    alpine_ready: bool,
}

#[derive(Deserialize)]
struct SetProviderKeyRequest {
    provider: String,
    api_key: String,
    base_url: Option<String>,
    set_default: Option<bool>,
}

#[derive(Deserialize)]
struct CreateSessionRequest {
    provider: Option<String>,
    model: Option<String>,
    approval_mode: Option<ApprovalMode>,
}

#[derive(Deserialize)]
struct UpdateSessionConfigRequest {
    provider: Option<String>,
    model: Option<String>,
    approval_mode: Option<ApprovalMode>,
}

#[derive(Deserialize)]
struct ApprovalRequest {
    tool_call_id: String,
    approved: bool,
}

#[derive(Deserialize)]
#[serde(tag = "type", rename_all = "snake_case")]
enum ClientWsMessage {
    Prompt {
        text: String,
    },
    Approve {
        tool_call_id: String,
        approved: bool,
    },
}

pub async fn run_server(
    config: NimbusConfig,
    workspace: PathBuf,
    host: String,
    port: u16,
    token: Option<String>,
) -> Result<()> {
    let mut initial_sessions = HashMap::new();
    for s in Session::load_all() {
        initial_sessions.insert(s.id.clone(), s);
    }

    let state = AppState {
        config: Arc::new(RwLock::new(config)),
        http_client: build_http_client()?,
        workspace: workspace.clone(),
        auth_token: token.clone(),
        sessions: Arc::new(RwLock::new(initial_sessions)),
        pending_approvals: Arc::new(Mutex::new(HashMap::new())),
    };

    let cors = CorsLayer::new()
        .allow_origin(Any)
        .allow_methods(Any)
        .allow_headers(Any);

    let app = Router::new()
        .route("/api/health", get(health))
        .route("/api/providers", get(list_providers))
        .route("/api/providers/key", post(set_provider_key))
        .route("/api/files", get(list_workspace_files))
        .route("/api/git/diff", get(git_diff))
        .route("/api/sessions", get(list_sessions).post(create_session))
        .route("/api/sessions/:id", get(get_session))
        .route("/api/sessions/:id/config", post(update_session_config))
        .route("/api/sessions/:id/approve", post(approve_tool_call))
        .route("/api/sessions/:id/undo", post(undo_session_edit))
        .route("/ws/sessions/:id", get(ws_session))
        .layer(cors)
        .with_state(state);

    let addr: SocketAddr = format!("{host}:{port}").parse()?;
    println!("Nimbus v{} daemon listening on http://{addr}", env!("CARGO_PKG_VERSION"));
    println!("Workspace: {}", workspace.display());
    if token.is_some() {
        println!("Auth: Bearer token enabled");
    } else {
        println!("Auth: disabled (use --token <secret> when exposing outside localhost)");
    }

    let listener = tokio::net::TcpListener::bind(addr).await?;
    axum::serve(listener, app).await?;
    Ok(())
}

fn check_auth(state: &AppState, headers: &HeaderMap, query_token: Option<&str>) -> bool {
    let Some(ref expected) = state.auth_token else {
        return true;
    };
    if let Some(q) = query_token {
        if q == expected {
            return true;
        }
    }
    if let Some(val) = headers.get("authorization").and_then(|v| v.to_str().ok()) {
        if let Some(bearer) = val.strip_prefix("Bearer ") {
            return bearer.trim() == expected;
        }
    }
    false
}

async fn health(State(state): State<AppState>) -> Json<HealthResponse> {
    let count = state.sessions.read().await.len();
    let default_provider = state.config.read().await.default_provider.clone();
    let alpine_ready = std::env::var("NIMBUS_PROOT_BIN")
        .ok()
        .zip(std::env::var("NIMBUS_ALPINE_ROOTFS").ok())
        .map(|(p, r)| std::path::Path::new(&p).exists() && std::path::Path::new(&r).join("bin/sh").exists())
        .unwrap_or(false);
    Json(HealthResponse {
        name: "nimbus",
        version: env!("CARGO_PKG_VERSION"),
        workspace: state.workspace.display().to_string(),
        default_provider,
        sessions_count: count,
        alpine_ready,
    })
}

async fn list_providers(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let cfg_guard = state.config.read().await;
    let items: Vec<serde_json::Value> = cfg_guard
        .providers
        .iter()
        .map(|(name, cfg)| {
            serde_json::json!({
                "name": name,
                "kind": cfg.kind,
                "default_model": cfg.default_model,
                "models": cfg.models,
                "has_key": cfg.resolve_api_key().is_some(),
            })
        })
        .collect();
    Json(items).into_response()
}

async fn set_provider_key(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
    Json(req): Json<SetProviderKeyRequest>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let mut cfg = state.config.write().await;
    if req.set_default.unwrap_or(false) {
        cfg.default_provider = req.provider.clone();
    }
    if let Err(e) = cfg.set_api_key(&req.provider, req.api_key, req.base_url) {
        return (StatusCode::BAD_REQUEST, e.to_string()).into_response();
    }
    Json(serde_json::json!({ "ok": true, "provider": req.provider })).into_response()
}

async fn list_workspace_files(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let mut files = Vec::new();
    for entry in WalkDir::new(&state.workspace)
        .max_depth(4)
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
            if let Ok(rel) = entry.path().strip_prefix(&state.workspace) {
                files.push(rel.display().to_string());
            }
        }
        if files.len() >= 300 {
            break;
        }
    }
    files.sort();
    Json(files).into_response()
}

async fn git_diff(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let status_out = Command::new("git")
        .args(["status", "--short"])
        .current_dir(&state.workspace)
        .output()
        .await;
    let diff_out = Command::new("git")
        .args(["diff"])
        .current_dir(&state.workspace)
        .output()
        .await;

    let status_text = status_out
        .map(|o| String::from_utf8_lossy(&o.stdout).to_string())
        .unwrap_or_default();
    let diff_text = diff_out
        .map(|o| String::from_utf8_lossy(&o.stdout).to_string())
        .unwrap_or_default();

    Json(serde_json::json!({
        "status": status_text,
        "diff": diff_text,
    }))
    .into_response()
}

async fn list_sessions(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let guard = state.sessions.read().await;
    let mut list: Vec<Session> = guard.values().cloned().collect();
    list.sort_by(|a, b| b.updated_at.cmp(&a.updated_at));
    Json(list).into_response()
}

async fn create_session(
    State(state): State<AppState>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
    Json(req): Json<CreateSessionRequest>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let cfg_guard = state.config.read().await;
    let provider_name = req
        .provider
        .unwrap_or_else(|| cfg_guard.default_provider.clone());
    let Ok(provider_cfg) = cfg_guard.get_provider(&provider_name) else {
        return (StatusCode::BAD_REQUEST, "Unknown provider").into_response();
    };
    let model = req
        .model
        .unwrap_or_else(|| provider_cfg.default_model.clone());
    let mode = req.approval_mode.unwrap_or(cfg_guard.approval_mode);
    drop(cfg_guard);

    let session = Session::new(state.workspace.clone(), provider_name, model, mode);
    let _ = session.save();
    state
        .sessions
        .write()
        .await
        .insert(session.id.clone(), session.clone());
    (StatusCode::CREATED, Json(session)).into_response()
}

async fn get_session(
    State(state): State<AppState>,
    Path(id): Path<String>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let guard = state.sessions.read().await;
    match guard.get(&id) {
        Some(s) => Json(s.clone()).into_response(),
        None => StatusCode::NOT_FOUND.into_response(),
    }
}

async fn update_session_config(
    State(state): State<AppState>,
    Path(id): Path<String>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
    Json(req): Json<UpdateSessionConfigRequest>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let mut guard = state.sessions.write().await;
    let Some(session) = guard.get_mut(&id) else {
        return StatusCode::NOT_FOUND.into_response();
    };
    if let Some(p) = req.provider {
        let cfg_guard = state.config.read().await;
        if let Ok(cfg) = cfg_guard.get_provider(&p) {
            session.provider = p;
            if req.model.is_none() {
                session.model = cfg.default_model.clone();
            }
        }
    }
    if let Some(m) = req.model {
        session.model = m;
    }
    if let Some(mode) = req.approval_mode {
        session.approval_mode = mode;
    }
    let _ = session.save();
    Json(session.clone()).into_response()
}

async fn undo_session_edit(
    State(state): State<AppState>,
    Path(id): Path<String>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let mut guard = state.sessions.write().await;
    let Some(session) = guard.get_mut(&id) else {
        return StatusCode::NOT_FOUND.into_response();
    };
    match session.undo_last_edit() {
        Ok(res) => Json(res).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, e.to_string()).into_response(),
    }
}

async fn approve_tool_call(
    State(state): State<AppState>,
    Path(_id): Path<String>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
    Json(req): Json<ApprovalRequest>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    let mut pending = state.pending_approvals.lock().await;
    if let Some(tx) = pending.remove(&req.tool_call_id) {
        let _ = tx.send(req.approved);
        return StatusCode::OK.into_response();
    }
    StatusCode::NOT_FOUND.into_response()
}

async fn ws_session(
    ws: WebSocketUpgrade,
    State(state): State<AppState>,
    Path(id): Path<String>,
    headers: HeaderMap,
    Query(q): Query<AuthQuery>,
) -> impl IntoResponse {
    if !check_auth(&state, &headers, q.token.as_deref()) {
        return StatusCode::UNAUTHORIZED.into_response();
    }
    ws.on_upgrade(move |socket| handle_ws(socket, state, id))
}

async fn handle_ws(socket: WebSocket, state: AppState, session_id: String) {
    let (mut ws_tx, mut ws_rx) = socket.split();
    let (evt_tx, mut evt_rx) = mpsc::unbounded_channel::<AgentEvent>();

    let writer = tokio::spawn(async move {
        while let Some(evt) = evt_rx.recv().await {
            if let Ok(json) = serde_json::to_string(&evt) {
                if ws_tx.send(Message::Text(json)).await.is_err() {
                    break;
                }
            }
        }
    });

    while let Some(Ok(msg)) = ws_rx.next().await {
        let Message::Text(raw) = msg else {
            continue;
        };
        let Ok(client_msg) = serde_json::from_str::<ClientWsMessage>(&raw) else {
            let _ = evt_tx.send(AgentEvent::Error {
                message: "Invalid WebSocket JSON payload".into(),
            });
            continue;
        };

        match client_msg {
            ClientWsMessage::Approve {
                tool_call_id,
                approved,
            } => {
                let mut pending = state.pending_approvals.lock().await;
                if let Some(tx) = pending.remove(&tool_call_id) {
                    let _ = tx.send(approved);
                }
            }
            ClientWsMessage::Prompt { text } => {
                let session_opt = state.sessions.read().await.get(&session_id).cloned();
                let Some(mut session) = session_opt else {
                    let _ = evt_tx.send(AgentEvent::Error {
                        message: format!("Session '{session_id}' not found"),
                    });
                    continue;
                };

                let state_clone = state.clone();
                let evt_tx_clone = evt_tx.clone();
                let sid = session_id.clone();

                tokio::spawn(async move {
                    let cfg_snapshot = state_clone.config.read().await.clone();
                    let _ = run_agent_turn(
                        &state_clone.http_client,
                        &cfg_snapshot,
                        &mut session,
                        text,
                        |evt| {
                            let _ = evt_tx_clone.send(evt);
                        },
                        |call, _preview| {
                            let pending_map = state_clone.pending_approvals.clone();
                            let call_id = call.id.clone();
                            async move {
                                let (tx, rx) = oneshot::channel();
                                pending_map.lock().await.insert(call_id, tx);
                                rx.await.unwrap_or(false)
                            }
                        },
                    )
                    .await;
                    state_clone.sessions.write().await.insert(sid, session);
                });
            }
        }
    }

    writer.abort();
}
