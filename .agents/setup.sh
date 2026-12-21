#!/usr/bin/env bash
set -euo pipefail

# Allow non-interactive shells sourcing ~/.bashrc to pick up exported env vars.
sed -i '/case \$- in/,/esac/d' "$HOME/.bashrc" 2>/dev/null || true

# Install JDK 17 required by android-app kotlin { jvmToolchain(17) }.
if [ ! -d /usr/lib/jvm/java-17-openjdk-amd64 ]; then
  sudo apt-get update -qq
  sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq openjdk-17-jdk-headless
fi

# Ensure Android SDK platform 36 and build-tools 36.0.0 are installed.
SDK_DIR="${ANDROID_HOME:-/opt/android-sdk}"
if command -v sdkmanager >/dev/null 2>&1 && [ -d "$SDK_DIR" ]; then
  PACKAGES=()
  [ -d "$SDK_DIR/platforms/android-36" ] || PACKAGES+=("platforms;android-36")
  [ -d "$SDK_DIR/build-tools/36.0.0" ] || PACKAGES+=("build-tools;36.0.0")
  if [ "${#PACKAGES[@]}" -gt 0 ]; then
    yes | sdkmanager --licenses >/dev/null 2>&1 || true
    sdkmanager "${PACKAGES[@]}"
  fi
fi

# Configure android-app/local.properties with Android SDK path.
if [ -d "$SDK_DIR" ] && [ -d "android-app" ]; then
  printf 'sdk.dir=%s\n' "$SDK_DIR" > android-app/local.properties
fi

# Configure Gradle init script to use Google's Maven Central mirror to avoid HTTP 429 rate limits.
mkdir -p "$HOME/.gradle/init.d"
cat > "$HOME/.gradle/init.d/maven-mirror.gradle" <<'EOF'
def mirrorUrl = "https://maven-central.storage-download.googleapis.com/maven2/"

def rewriteRepos = { repos ->
    repos.all { repo ->
        if (repo instanceof MavenArtifactRepository) {
            def u = repo.url.toString()
            if (u.startsWith("https://repo.maven.apache.org/maven2") || u.startsWith("https://repo1.maven.org/maven2")) {
                repo.setUrl(mirrorUrl)
            }
        }
    }
}

gradle.settingsEvaluated { settings ->
    rewriteRepos(settings.pluginManagement.repositories)
    rewriteRepos(settings.dependencyResolutionManagement.repositories)
}

gradle.allprojects { proj ->
    rewriteRepos(proj.buildscript.repositories)
    rewriteRepos(proj.repositories)
}
EOF
