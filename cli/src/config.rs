use anyhow::{Context, Result};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub enum ApprovalMode {
    /// Ask before every file edit or shell command.
    Suggest,
    /// Auto-apply file edits, ask before shell commands.
    AutoEdit,
    /// Run all tools without asking.
    FullAuto,
}

impl Default for ApprovalMode {
    fn default() -> Self {
        Self::Suggest
    }
}

impl ApprovalMode {
    pub fn as_str(&self) -> &'static str {
        match self {
            Self::Suggest => "suggest",
            Self::AutoEdit => "auto-edit",
            Self::FullAuto => "full-auto",
        }
    }

    pub fn parse(s: &str) -> Option<Self> {
        match s.trim().to_lowercase().as_str() {
            "suggest" => Some(Self::Suggest),
            "auto-edit" | "autoedit" => Some(Self::AutoEdit),
            "full-auto" | "fullauto" | "yolo" => Some(Self::FullAuto),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ProviderKind {
    OpenAi,
    Gemini,
    Anthropic,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProviderConfig {
    pub kind: ProviderKind,
    pub base_url: String,
    pub api_key_env: Option<String>,
    pub api_key: Option<String>,
    pub default_model: String,
    #[serde(default)]
    pub models: Vec<String>,
}

impl ProviderConfig {
    pub fn resolve_api_key(&self) -> Option<String> {
        if let Some(ref key) = self.api_key {
            if !key.trim().is_empty() {
                return Some(key.trim().to_string());
            }
        }
        if let Some(ref env_name) = self.api_key_env {
            if let Ok(val) = std::env::var(env_name) {
                if !val.trim().is_empty() {
                    return Some(val.trim().to_string());
                }
            }
        }
        None
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct NimbusConfig {
    pub default_provider: String,
    #[serde(default)]
    pub approval_mode: ApprovalMode,
    #[serde(default = "default_max_steps")]
    pub max_steps: usize,
    #[serde(default = "default_shell_timeout")]
    pub shell_timeout_secs: u64,
    pub providers: HashMap<String, ProviderConfig>,
}

fn default_max_steps() -> usize {
    24
}

fn default_shell_timeout() -> u64 {
    60
}

impl Default for NimbusConfig {
    fn default() -> Self {
        let mut providers = HashMap::new();

        providers.insert(
            "gemini".into(),
            ProviderConfig {
                kind: ProviderKind::Gemini,
                base_url: "https://generativelanguage.googleapis.com/v1beta".into(),
                api_key_env: Some("GEMINI_API_KEY".into()),
                api_key: None,
                default_model: "gemini-2.5-pro".into(),
                models: vec![
                    "gemini-2.5-pro".into(),
                    "gemini-2.5-flash".into(),
                ],
            },
        );

        providers.insert(
            "openai".into(),
            ProviderConfig {
                kind: ProviderKind::OpenAi,
                base_url: "https://api.openai.com/v1".into(),
                api_key_env: Some("OPENAI_API_KEY".into()),
                api_key: None,
                default_model: "gpt-4.1".into(),
                models: vec![
                    "gpt-4.1".into(),
                    "o3".into(),
                    "o4-mini".into(),
                ],
            },
        );

        providers.insert(
            "openrouter".into(),
            ProviderConfig {
                kind: ProviderKind::OpenAi,
                base_url: "https://openrouter.ai/api/v1".into(),
                api_key_env: Some("OPENROUTER_API_KEY".into()),
                api_key: None,
                default_model: "google/gemini-2.5-pro".into(),
                models: vec![
                    "google/gemini-2.5-pro".into(),
                    "anthropic/claude-sonnet-4".into(),
                    "openai/gpt-4.1".into(),
                    "deepseek/deepseek-r1".into(),
                ],
            },
        );

        providers.insert(
            "anthropic".into(),
            ProviderConfig {
                kind: ProviderKind::Anthropic,
                base_url: "https://api.anthropic.com/v1".into(),
                api_key_env: Some("ANTHROPIC_API_KEY".into()),
                api_key: None,
                default_model: "claude-sonnet-4-20250514".into(),
                models: vec![
                    "claude-sonnet-4-20250514".into(),
                    "claude-opus-4-20250514".into(),
                ],
            },
        );

        providers.insert(
            "ollama".into(),
            ProviderConfig {
                kind: ProviderKind::OpenAi,
                base_url: "http://127.0.0.1:11434/v1".into(),
                api_key_env: None,
                api_key: Some("ollama".into()),
                default_model: "qwen2.5-coder:14b".into(),
                models: vec!["qwen2.5-coder:14b".into(), "deepseek-r1:14b".into()],
            },
        );

        Self {
            default_provider: "gemini".into(),
            approval_mode: ApprovalMode::Suggest,
            max_steps: default_max_steps(),
            shell_timeout_secs: default_shell_timeout(),
            providers,
        }
    }
}

pub fn config_dir() -> PathBuf {
    if let Ok(xdg) = std::env::var("XDG_CONFIG_HOME") {
        PathBuf::from(xdg).join("nimbus")
    } else if let Ok(home) = std::env::var("HOME") {
        PathBuf::from(home).join(".config").join("nimbus")
    } else {
        PathBuf::from(".nimbus")
    }
}

pub fn data_dir() -> PathBuf {
    if let Ok(xdg) = std::env::var("XDG_DATA_HOME") {
        PathBuf::from(xdg).join("nimbus")
    } else if let Ok(home) = std::env::var("HOME") {
        PathBuf::from(home).join(".local").join("share").join("nimbus")
    } else {
        PathBuf::from(".nimbus-data")
    }
}

pub fn config_path() -> PathBuf {
    config_dir().join("config.toml")
}

impl NimbusConfig {
    pub fn load_or_default() -> Result<Self> {
        let path = config_path();
        if !path.exists() {
            return Ok(Self::default());
        }
        let raw = fs::read_to_string(&path)
            .with_context(|| format!("Failed to read config at {}", path.display()))?;
        let parsed: Self = toml::from_str(&raw)
            .with_context(|| format!("Failed to parse TOML config at {}", path.display()))?;
        Ok(parsed)
    }

    pub fn save_default_if_missing() -> Result<PathBuf> {
        let path = config_path();
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        if !path.exists() {
            let content = toml::to_string_pretty(&Self::default())?;
            fs::write(&path, content)?;
        }
        Ok(path)
    }

    pub fn get_provider(&self, name: &str) -> Result<&ProviderConfig> {
        self.providers
            .get(name)
            .with_context(|| format!("Unknown provider '{name}'. Check {}", config_path().display()))
    }
}

pub fn normalize_workspace(path: Option<PathBuf>) -> Result<PathBuf> {
    let dir = match path {
        Some(p) => p,
        None => std::env::current_dir().context("Failed to read current directory")?,
    };
    let canon = dir
        .canonicalize()
        .with_context(|| format!("Workspace path does not exist: {}", dir.display()))?;
    Ok(canon)
}

pub fn resolve_workspace_path(workspace: &Path, rel: &str) -> Result<PathBuf> {
    let candidate = if Path::new(rel).is_absolute() {
        PathBuf::from(rel)
    } else {
        workspace.join(rel)
    };
    // Lexical normalization so new files inside workspace are allowed while blocking ../ escapes
    let mut normalized = PathBuf::new();
    for comp in candidate.components() {
        use std::path::Component;
        match comp {
            Component::Prefix(p) => normalized.push(p.as_os_str()),
            Component::RootDir => normalized.push(comp.as_os_str()),
            Component::CurDir => {}
            Component::ParentDir => {
                normalized.pop();
            }
            Component::Normal(c) => normalized.push(c),
        }
    }
    if !normalized.starts_with(workspace) {
        anyhow::bail!(
            "Path '{}' escapes workspace root '{}'",
            rel,
            workspace.display()
        );
    }
    Ok(normalized)
}
