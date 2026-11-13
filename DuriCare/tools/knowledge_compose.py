"""Operator-only four-file Compose preflight. Never emits resolved configuration."""
import argparse
import json
import re
import subprocess
from pathlib import Path


class Refused(Exception):
    pass


def compose_args(app, release, runtime, image):
    if not re.fullmatch(r"duricare-backend:(release|rollback)-[0-9]+", image):
        raise Refused("IMAGE_TAG")
    files = [app / "compose.backend.yml", release / "compose.image.yml",
             Path("/opt/duricare/import-config/compose.import.yml"), runtime]
    return ["docker", "compose", "--project-name", "duricare", "--project-directory", str(app),
            "--env-file", str(app / ".env.production"),
            *[part for file in files for part in ("-f", str(file))]]


def validate(config, image):
    service = config.get("services", {}).get("backend", {})
    env = service.get("environment", {})
    required = {
        "SPRING_JPA_HIBERNATE_DDL_AUTO": "validate", "SPRING_SQL_INIT_MODE": "never",
        "QDRANT_INITIALIZE_SCHEMA": "false", "KNOWLEDGE_INGEST_ON_STARTUP": "false",
        "KNOWLEDGE_IMPORT_ENABLED": "true", "KNOWLEDGE_PUBLICATION_API_ENABLED": "true",
        "KNOWLEDGE_PUBLICATION_BINDINGS_ENABLED": "true", "KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED": "true",
        "KNOWLEDGE_IMPORT_ADMISSION_CONNECTION_MODE": "DIRECT",
    }
    for key, expected in required.items():
        if str(env.get(key, "")) != expected:
            raise Refused("REQUIRED_SETTING_" + key)
    for key in ("KNOWLEDGE_PUBLICATION_WORKER_ENABLED", "KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED"):
        if str(env.get(key, "")) not in ("true", "false"):
            raise Refused("EXPLICIT_GATE_" + key)
    if env["KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED"] == "true" and env["KNOWLEDGE_PUBLICATION_WORKER_ENABLED"] != "true":
        raise Refused("ACTIVATION_WITHOUT_WORKER")
    if service.get("image") != image:
        raise Refused("IMAGE_OVERRIDE")
    for key in ("SPRING_APPLICATION_JSON", "SPRING_CONFIG_LOCATION", "SPRING_CONFIG_ADDITIONAL_LOCATION",
                "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "JAVA_OPTS"):
        if env.get(key):
            raise Refused("UNREVIEWED_OVERRIDE_" + key)
    if service.get("entrypoint") != ["java", "-Xms256m", "-Xmx1g", "-jar", "/app/app.jar"] or service.get("command"):
        raise Refused("UNREVIEWED_JAVA_COMMAND")
    mounts = {v.get("target"): v for v in service.get("volumes", []) if isinstance(v, dict)}
    manifest = mounts.get("/etc/duricare/rag/acceptance.json", {})
    if not manifest.get("read_only") or manifest.get("source") != "/opt/duricare/rag-binding/acceptance.json":
        raise Refused("BINDING_MOUNT")
    if not re.fullmatch(r"[0-9a-f]{64}", str(env.get("KNOWLEDGE_PUBLICATION_BINDINGS_MANIFEST_SHA256", ""))):
        raise Refused("BINDING_HASH")
    if env.get("KNOWLEDGE_PUBLICATION_BINDINGS_MANIFEST_LOCATION") != "file:///etc/duricare/rag/acceptance.json":
        raise Refused("BINDING_LOCATION")
    root = env.get("KNOWLEDGE_IMPORT_PRIVATE_ROOT")
    if not root or root not in mounts or mounts[root].get("read_only"):
        raise Refused("IMPORT_STORAGE_MOUNT")
    topology = mounts.get(env.get("KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_FILE"), {})
    if not topology.get("read_only"):
        raise Refused("IMPORT_TOPOLOGY_MOUNT")
    if env.get("QDRANT_COLLECTION_NAME") == "duricare_knowledge" or not env.get("QDRANT_COLLECTION_NAME"):
        raise Refused("UNPROVEN_LEGACY_IDENTITY")


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--app-dir", type=Path, required=True)
    p.add_argument("--release-dir", type=Path, required=True)
    p.add_argument("--runtime-file", type=Path, required=True)
    p.add_argument("--image", required=True)
    p.add_argument("--execute", action="store_true", help="Explicit operator deployment action")
    a = p.parse_args()
    import os
    env = dict(os.environ, DEPLOY_IMAGE=a.image)
    args = compose_args(a.app_dir, a.release_dir, a.runtime_file, a.image)
    try:
        result = subprocess.run(["sudo", "-n", "env", "DEPLOY_IMAGE=" + a.image, *args, "config", "--format", "json"],
                                capture_output=True, check=True, env=env)
        validate(json.loads(result.stdout), a.image)
        if a.execute:
            subprocess.run(["sudo", "-n", "env", "DEPLOY_IMAGE=" + a.image, *args,
                            "up", "-d", "--no-build", "--pull", "never", "--no-deps", "--force-recreate", "backend"],
                           capture_output=True, check=True, env=env)
        print(json.dumps({"status": "RECREATE_COMPLETED_NEEDS_ACCEPTANCE" if a.execute else "PREFLIGHT_PASS_NO_MUTATION"}))
    except (Refused, subprocess.SubprocessError, OSError, ValueError) as exc:
        # Compose output may contain resolved secrets: never echo stdout/stderr or exception text.
        print(json.dumps({"status": "REFUSED", "code": str(exc) if isinstance(exc, Refused) else "COMPOSE_FAILED_OUTPUT_WITHHELD"}))
        raise SystemExit(1)


if __name__ == "__main__":
    main()
