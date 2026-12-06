mod agent;
mod cli;
mod config;
mod providers;
mod server;
mod tools;

use anyhow::Result;
use clap::{Parser, Subcommand};
use config::{normalize_workspace, ApprovalMode, NimbusConfig};
use std::path::PathBuf;

#[derive(Parser, Debug)]
#[command(
    name = "nimbus",
    version,
    about = "Nimbus — fast Rust coding agent CLI & lightweight daemon for Android Material 3 Expressive shell"
)]
struct Cli {
    /// Working directory for the coding agent (defaults to current directory)
    #[arg(short = 'C', long, global = true)]
    workspace: Option<PathBuf>,

    /// Provider name from config.toml (gemini, openai, openrouter, anthropic, ollama)
    #[arg(short = 'p', long, global = true)]
    provider: Option<String>,

    /// Model ID override
    #[arg(short = 'm', long, global = true)]
    model: Option<String>,

    /// Approval mode: suggest, auto-edit, full-auto
    #[arg(long, global = true)]
    mode: Option<String>,

    #[command(subcommand)]
    command: Option<Commands>,
}

#[derive(Subcommand, Debug)]
enum Commands {
    /// Run a single non-interactive prompt and exit
    Run {
        /// Prompt to execute
        prompt: String,
    },
    /// Start the lightweight HTTP + WebSocket daemon for Android / remote clients
    Serve {
        /// Host address to bind
        #[arg(long, default_value = "127.0.0.1")]
        host: String,
        /// Port to bind
        #[arg(long, default_value_t = 8787)]
        port: u16,
        /// Optional Bearer auth token (recommended when binding 0.0.0.0)
        #[arg(long, env = "NIMBUS_TOKEN")]
        token: Option<String>,
    },
    /// Create starter ~/.config/nimbus/config.toml
    Init,
    /// List configured providers and available models
    Models,
}

#[tokio::main]
async fn main() -> Result<()> {
    let args = Cli::parse();
    let cfg = NimbusConfig::load_or_default()?;

    match args.command {
        Some(Commands::Init) => {
            let path = NimbusConfig::save_default_if_missing()?;
            println!("Config ready at {}", path.display());
            return Ok(());
        }
        Some(Commands::Models) => {
            let mut names: Vec<&String> = cfg.providers.keys().collect();
            names.sort();
            for name in names {
                let p = &cfg.providers[name];
                let key_status = if p.resolve_api_key().is_some() {
                    "key OK"
                } else {
                    "no key"
                };
                println!("{} ({:?}, {}) -> default: {}", name, p.kind, key_status, p.default_model);
                for m in &p.models {
                    println!("  - {m}");
                }
            }
            return Ok(());
        }
        Some(Commands::Serve { host, port, token }) => {
            let workspace = normalize_workspace(args.workspace)?;
            return server::run_server(cfg, workspace, host, port, token).await;
        }
        Some(Commands::Run { prompt }) => {
            let workspace = normalize_workspace(args.workspace)?;
            let provider = args.provider.unwrap_or_else(|| cfg.default_provider.clone());
            let provider_cfg = cfg.get_provider(&provider)?;
            let model = args
                .model
                .unwrap_or_else(|| provider_cfg.default_model.clone());
            let mode = args
                .mode
                .as_deref()
                .and_then(ApprovalMode::parse)
                .unwrap_or(cfg.approval_mode);
            return cli::run_one_shot(&cfg, workspace, provider, model, mode, prompt).await;
        }
        None => {
            let workspace = normalize_workspace(args.workspace)?;
            let provider = args.provider.unwrap_or_else(|| cfg.default_provider.clone());
            let provider_cfg = cfg.get_provider(&provider)?;
            let model = args
                .model
                .unwrap_or_else(|| provider_cfg.default_model.clone());
            let mode = args
                .mode
                .as_deref()
                .and_then(ApprovalMode::parse)
                .unwrap_or(cfg.approval_mode);
            return cli::run_interactive(&cfg, workspace, provider, model, mode).await;
        }
    }
}
