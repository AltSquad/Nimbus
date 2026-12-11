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

fn openai_provider(
    base_url: &str,
    env_var: Option<&str>,
    api_key: Option<&str>,
    default_model: &str,
    models: &[&str],
) -> ProviderConfig {
    ProviderConfig {
        kind: ProviderKind::OpenAi,
        base_url: base_url.into(),
        api_key_env: env_var.map(Into::into),
        api_key: api_key.map(Into::into),
        default_model: default_model.into(),
        models: models.iter().map(|s| (*s).into()).collect(),
    }
}

pub fn default_providers() -> HashMap<String, ProviderConfig> {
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
                "gemini-2.5-flash-lite".into(),
            ],
        },
    );

    providers.insert(
        "openai".into(),
        openai_provider(
            "https://api.openai.com/v1",
            Some("OPENAI_API_KEY"),
            None,
            "gpt-4.1",
            &["gpt-4.1", "gpt-4.1-mini", "o3", "o4-mini"],
        ),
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
                "claude-3-7-sonnet-latest".into(),
            ],
        },
    );

    providers.insert(
        "openrouter".into(),
        openai_provider(
            "https://openrouter.ai/api/v1",
            Some("OPENROUTER_API_KEY"),
            None,
            "google/gemini-2.5-pro",
            &[
                "google/gemini-2.5-pro",
                "anthropic/claude-sonnet-4",
                "openai/gpt-4.1",
                "deepseek/deepseek-r1",
                "qwen/qwen3-coder",
            ],
        ),
    );

    providers.insert(
        "deepseek".into(),
        openai_provider(
            "https://api.deepseek.com/v1",
            Some("DEEPSEEK_API_KEY"),
            None,
            "deepseek-chat",
            &["deepseek-chat", "deepseek-reasoner"],
        ),
    );

    providers.insert(
        "groq".into(),
        openai_provider(
            "https://api.groq.com/openai/v1",
            Some("GROQ_API_KEY"),
            None,
            "llama-3.3-70b-versatile",
            &[
                "llama-3.3-70b-versatile",
                "qwen-qwq-32b",
                "deepseek-r1-distill-llama-70b",
            ],
        ),
    );

    providers.insert(
        "xai".into(),
        openai_provider(
            "https://api.x.ai/v1",
            Some("XAI_API_KEY"),
            None,
            "grok-3",
            &["grok-3", "grok-3-mini", "grok-2-latest"],
        ),
    );

    providers.insert(
        "mistral".into(),
        openai_provider(
            "https://api.mistral.ai/v1",
            Some("MISTRAL_API_KEY"),
            None,
            "codestral-latest",
            &[
                "codestral-latest",
                "mistral-large-latest",
                "devstral-small-2505",
            ],
        ),
    );

    providers.insert(
        "together".into(),
        openai_provider(
            "https://api.together.xyz/v1",
            Some("TOGETHER_API_KEY"),
            None,
            "Qwen/Qwen2.5-Coder-32B-Instruct",
            &[
                "Qwen/Qwen2.5-Coder-32B-Instruct",
                "deepseek-ai/DeepSeek-R1",
                "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            ],
        ),
    );

    providers.insert(
        "fireworks".into(),
        openai_provider(
            "https://api.fireworks.ai/inference/v1",
            Some("FIREWORKS_API_KEY"),
            None,
            "accounts/fireworks/models/deepseek-r1",
            &[
                "accounts/fireworks/models/deepseek-r1",
                "accounts/fireworks/models/qwen2p5-coder-32b-instruct",
                "accounts/fireworks/models/llama-v3p3-70b-instruct",
            ],
        ),
    );

    providers.insert(
        "cerebras".into(),
        openai_provider(
            "https://api.cerebras.ai/v1",
            Some("CEREBRAS_API_KEY"),
            None,
            "llama-3.3-70b",
            &["llama-3.3-70b", "qwen-3-32b"],
        ),
    );

    providers.insert(
        "sambanova".into(),
        openai_provider(
            "https://api.sambanova.ai/v1",
            Some("SAMBANOVA_API_KEY"),
            None,
            "DeepSeek-R1",
            &["DeepSeek-R1", "Meta-Llama-3.3-70B-Instruct"],
        ),
    );

    providers.insert(
        "perplexity".into(),
        openai_provider(
            "https://api.perplexity.ai",
            Some("PERPLEXITY_API_KEY"),
            None,
            "sonar-pro",
            &["sonar-pro", "sonar-reasoning-pro"],
        ),
    );

    providers.insert(
        "cohere".into(),
        openai_provider(
            "https://api.cohere.ai/compatibility/v1",
            Some("COHERE_API_KEY"),
            None,
            "command-a-03-2025",
            &["command-a-03-2025", "command-r-plus-08-2024"],
        ),
    );

    providers.insert(
        "nvidia".into(),
        openai_provider(
            "https://integrate.api.nvidia.com/v1",
            Some("NVIDIA_API_KEY"),
            None,
            "deepseek-ai/deepseek-r1",
            &[
                "deepseek-ai/deepseek-r1",
                "qwen/qwen2.5-coder-32b-instruct",
            ],
        ),
    );

    providers.insert(
        "github".into(),
        openai_provider(
            "https://models.inference.ai.azure.com",
            Some("GITHUB_TOKEN"),
            None,
            "gpt-4.1",
            &["gpt-4.1", "DeepSeek-R1", "o3-mini"],
        ),
    );

    providers.insert(
        "qwen".into(),
        openai_provider(
            "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
            Some("DASHSCOPE_API_KEY"),
            None,
            "qwen3-coder-plus",
            &["qwen3-coder-plus", "qwen-max", "qwq-32b"],
        ),
    );

    providers.insert(
        "ollama".into(),
        openai_provider(
            "http://127.0.0.1:11434/v1",
            None,
            Some("ollama"),
            "qwen2.5-coder:14b",
            &["qwen2.5-coder:14b", "deepseek-r1:14b", "qwen3:14b"],
        ),
    );

    providers.insert(
        "lmstudio".into(),
        openai_provider(
            "http://127.0.0.1:1234/v1",
            None,
            Some("lm-studio"),
            "local-model",
            &["local-model"],
        ),
    );

    providers.insert(
        "custom".into(),
        openai_provider(
            "http://127.0.0.1:8080/v1",
            Some("CUSTOM_API_KEY"),
            None,
            "default",
            &["default"],
        ),
    );

    providers
}

impl Default for NimbusConfig {
    fn default() -> Self {
        Self {
            default_provider: "gemini".into(),
            approval_mode: ApprovalMode::Suggest,
            max_steps: default_max_steps(),
            shell_timeout_secs: default_shell_timeout(),
            providers: default_providers(),
        }
    }
}

pub fn config_dir() -> PathBuf {
    if let Ok(xdg) = std::env::var("XDG_CONFIG_HOME") {
        if !xdg.trim().is_empty() {
            return PathBuf::from(xdg).join("nimbus");
        }
    }
    #[cfg(windows)]
    if let Ok(appdata) = std::env::var("APPDATA") {
        if !appdata.trim().is_empty() {
            return PathBuf::from(appdata).join("nimbus");
        }
    }
    if let Ok(home) = std::env::var("HOME") {
        if !home.trim().is_empty() {
            return PathBuf::from(home).join(".config").join("nimbus");
        }
    }
    if let Ok(profile) = std::env::var("USERPROFILE") {
        if !profile.trim().is_empty() {
            return PathBuf::from(profile).join(".config").join("nimbus");
        }
    }
    PathBuf::from(".nimbus")
}

pub fn data_dir() -> PathBuf {
    if let Ok(xdg) = std::env::var("XDG_DATA_HOME") {
        if !xdg.trim().is_empty() {
            return PathBuf::from(xdg).join("nimbus");
        }
    }
    #[cfg(windows)]
    if let Ok(local) = std::env::var("LOCALAPPDATA") {
        if !local.trim().is_empty() {
            return PathBuf::from(local).join("nimbus");
        }
    }
    if let Ok(home) = std::env::var("HOME") {
        if !home.trim().is_empty() {
            return PathBuf::from(home).join(".local").join("share").join("nimbus");
        }
    }
    if let Ok(profile) = std::env::var("USERPROFILE") {
        if !profile.trim().is_empty() {
            return PathBuf::from(profile).join(".nimbus-data");
        }
    }
    PathBuf::from(".nimbus-data")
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
        let mut parsed: Self = toml::from_str(&raw)
            .with_context(|| format!("Failed to parse TOML config at {}", path.display()))?;
        // Merge any newly added built-in providers without overwriting user overrides.
        for (name, preset) in default_providers() {
            parsed.providers.entry(name).or_insert(preset);
        }
        Ok(parsed)
    }

    pub fn save(&self) -> Result<PathBuf> {
        let path = config_path();
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let content = toml::to_string_pretty(self)?;
        fs::write(&path, content)?;
        Ok(path)
    }

    pub fn save_default_if_missing() -> Result<PathBuf> {
        let path = config_path();
        if !path.exists() {
            return Self::default().save();
        }
        Ok(path)
    }

    pub fn set_api_key(&mut self, provider: &str, key: String, base_url: Option<String>) -> Result<PathBuf> {
        let entry = self
            .providers
            .get_mut(provider)
            .with_context(|| format!("Unknown provider '{provider}'. Run `nimbus models` to see all providers."))?;
        entry.api_key = Some(key.trim().to_string());
        if let Some(url) = base_url {
            if !url.trim().is_empty() {
                entry.base_url = url.trim().trim_end_matches('/').to_string();
            }
        }
        self.save()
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
    #[cfg(windows)]
    {
        if let Some(s) = canon.to_str() {
            if let Some(stripped) = s.strip_prefix(r"\\?\") {
                return Ok(PathBuf::from(stripped));
            }
        }
    }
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
