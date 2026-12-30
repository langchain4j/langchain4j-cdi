#!/bin/bash
# Made using Junie
# Common script for Ollama setup (local/docker/podman)
MODEL=${OLLAMA_MODEL:-"llama3.1:latest"}

# Function to check if a command exists
command_exists() {
    command -v "$1" >/dev/null 2>&1
}

# Where the examples find Ollama
OLLAMA_URL="http://localhost:11434"

# Function to check if an Ollama already answers, however it was started (locally, in a container, by another user)
ollama_answers() {
    command_exists curl && curl -fs -m 5 "${OLLAMA_URL}/api/version" >/dev/null 2>&1
}

# Function to pull $MODEL through the running Ollama, unless it has it
ensure_model() {
    if curl -fs -m 10 "${OLLAMA_URL}/api/show" -d "{\"model\": \"${MODEL}\"}" >/dev/null 2>&1; then
        echo "The ${MODEL} model is available."
        return 0
    fi
    echo "Pulling ${MODEL} model, this can take several minutes..."
    # The status is 200 even when the pull fails: the last line of the answer tells
    if ! curl -sS "${OLLAMA_URL}/api/pull" -d "{\"model\": \"${MODEL}\"}" | tail -n 1 | grep -q '"status":"success"'; then
        echo "Error: the ${MODEL} model could not be pulled."
        return 1
    fi
}

# Function to setup Ollama and return variables
setup_ollama() {
    local OLLAMA_PID=""
    local CONTAINER_PID=""
    local CONTAINER_ENGINE=""

    # Use the Ollama that is running, if any. No variable is set, so cleanup_ollama leaves it running
    if ollama_answers; then
        echo "Using the Ollama that is already running at ${OLLAMA_URL}."
        ensure_model
        return
    fi

    # Check if Ollama is installed locally
    if command_exists ollama; then
        echo "Ollama is installed locally."
        
        # Check if Ollama is already running
        if pgrep -x "ollama" >/dev/null; then
            echo "Ollama is already running."
        else
            echo "Starting Ollama locally..."
            ollama serve &
            OLLAMA_PID=$!
            echo "Ollama started with PID: $OLLAMA_PID"
            # Give it a moment to start up
            sleep 2
        fi
        
        # Pull $MODEL model if not already present
        if ! ollama list | grep -q "${MODEL}"; then
            echo "Pulling ${MODEL} model..."
            ollama pull ${MODEL}
        fi
    else
        echo "Ollama is not installed locally. Checking for container engines..."
        
        # Check for podman or docker
        if command_exists podman; then
            CONTAINER_ENGINE="podman"
            echo "Using podman as container engine."
        elif command_exists docker; then
            CONTAINER_ENGINE="docker"
            echo "Using docker as container engine."
        else
            echo "Error: Neither Ollama, podman, nor docker is available. Please install one of them."
            return 1
        fi
        
        # Stop any existing Ollama container
        echo "Stopping any existing Ollama container..."
        $CONTAINER_ENGINE stop ollama >/dev/null 2>&1
        
        # Start Ollama container
        echo "Starting Ollama container..."
        $CONTAINER_ENGINE run -d --name ollama --replace --pull=always --restart=always -p 11434:11434 -v ollama:/root/.ollama --stop-signal=SIGKILL docker.io/ollama/ollama
        CONTAINER_PID=1  # Just a flag to indicate we're using a container
        
        # Give it a moment to start up
        sleep 2
        
        # Pull llama3.1 model if needed
        echo "Ensuring ${MODEL} model is available..."
        $CONTAINER_ENGINE exec ollama ollama pull "${MODEL}"
    fi

    # Export variables to be used by the calling script
    export OLLAMA_PID="$OLLAMA_PID"
    export CONTAINER_PID="$CONTAINER_PID"
    export CONTAINER_ENGINE="$CONTAINER_ENGINE"
}

# Function to cleanup Ollama
cleanup_ollama() {
    echo "Cleaning up Ollama..."
    if [ -n "${CONTAINER_PID:-}" ]; then
        # Only attempt to stop the container if we have a container engine
        if [ -n "${CONTAINER_ENGINE:-}" ]; then
            echo "Stopping Ollama container..."
            ${CONTAINER_ENGINE} stop ollama >/dev/null 2>&1 || true
        fi
    elif [ -n "${OLLAMA_PID:-}" ]; then
        echo "Stopping local Ollama service..."
        kill "${OLLAMA_PID}" >/dev/null 2>&1 || true
    fi
}