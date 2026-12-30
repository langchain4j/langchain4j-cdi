#!/bin/bash
# Source the common Ollama setup script
SCRIPT_DIR="$(dirname "$(readlink -f "$0")")"
source "$SCRIPT_DIR/../ollama-setup.sh"

# Stops the Ollama this script started, however the script ends
trap cleanup_ollama EXIT
# Ctrl+C stops the server, then the script
trap 'exit 130' SIGINT SIGTERM

# Setup Ollama
setup_ollama

# Builds the application and provisions a WildFly server with the application deployed
mvn -f "$SCRIPT_DIR/pom.xml" clean package || exit 1

# The arguments go to the server, system properties for instance
"$SCRIPT_DIR/target/server/bin/standalone.sh" "$@"
