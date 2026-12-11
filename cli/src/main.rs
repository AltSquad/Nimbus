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
    about = "Nimbus — ultra-fast Rust coding agent CLI & daemon for Windows, Linux & Android"
)]
struct Cli {
    /// Working directory for the coding agent (defaults to current directory)
    #[arg(short = 'C', long, global = true)]
    workspace: Option<PathBuf>,

    /// Provider name (gemini, openai, anthropic, openrouter, deepseek, groq, xai, mistral, together, fireworks, cerebras, sambanova, perplexity, cohere, nvidia, github, qwen, ollama, lmstudio, custom)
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
    /// Save an API key for any provider directly to config.toml
    Login {
        /// Provider name (e.g. gemini, openai, deepseek, openrouter, groq, xai)
        provider: String,
        /// API key value
        api_key: String,
        /// Optional custom OpenAI-compatible base URL
        #[arg(long)]
        base_url: Option<String>,
        /// Also set this provider as the default
        #[arg(long)]
        default: bool,
    },
    /// Create starter config.toml with all 20 built-in providers
    Init,
    /// List all configured providers and available models
    Models,
}

#[tokio::main]
async fn main() -> Result<()> {
    let args = Cli::parse();
    let mut cfg = NimbusConfig::load_or_default()?;

    match args.command {
        Some(Commands::Init) => {
            let path = NimbusConfig::save_default_if_missing()?;
            println!("Config ready at {}", path.display());
            return Ok(());
        }
        Some(Commands::Login {
            provider,
            api_key,
            base_url,
            default,
        }) => {
            if default {
                cfg.default_provider = provider.clone();
            }
            let path = cfg.set_api_key(&provider, api_key, base_url)?;
            println!(
                "Saved API key for '{}' in {}{}",
                provider,
                path.display(),
                if default { " (set as default)" } else { "" }
            );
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
                println!(
                    "{:<12} ({:?}, {}) -> default: {}",
                    name, p.kind, key_status, p.default_model
                );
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
            return cli::run_interactive(&mut cfg, workspace, provider, model, mode).await;
        }
    }
}
