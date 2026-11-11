"""KNOWLEDGE-IMPORT-002: fresh, network-none Docker module acceptance.

No live credentials, ports, external calls, volume deletion, or production launcher.
Requires a locally packaged production JAR and compiled test companions. Receipts
explicitly distinguish a module launcher from the complete production application.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import time

ROOT = Path(__file__).resolve().parents[1]
LABEL = "duricare.knowledge-import-002"


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


class Run:
    def __init__(self, out):
        self.out = out.resolve()
        self.out.mkdir(parents=True, exist_ok=False)
        shutil.copyfile(Path(__file__), self.out / "operator-executed.py")
        self.nonce = secrets.token_hex(8)
        self.prefix = "test-ki002-" + self.nonce
        self.schema = "test_ki002_" + self.nonce
        self.pg = self.prefix + "-pg"
        self.state = self.prefix + "-state"
        self.image = self.prefix + ":fixture"
        self.created = []
        self.checks = []
        self.env = {}

    def docker(self, *args, data=None, timeout=120, ok=True):
        r = subprocess.run(["docker", *map(str, args)], input=data, capture_output=True, timeout=timeout, cwd=ROOT)
        if ok and r.returncode:
            # Raw daemon/process output can contain credentials. Keep private; never echo.
            (self.out / "private-command-error.bin").write_bytes(r.stdout + r.stderr)
            raise RuntimeError("DOCKER_COMMAND_FAILED; private output retained")
        return r

    def write(self, name, value):
        (self.out / name).write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")

    def checked(self, name, value):
        self.checks.append({"name": name, "result": "PASS" if value else "FAIL"})
        self.write("checks.json", self.checks)
        if not value:
            raise RuntimeError(name)

    def owned(self, name):
        item = json.loads(self.docker("inspect", name).stdout)[0]
        if item["Config"]["Labels"].get(LABEL) != self.nonce:
            raise RuntimeError("Exact task ownership mismatch")
        return item

    def provision(self):
        jar = ROOT / "target/DuriCare-0.0.1-SNAPSHOT.jar"
        classes = ROOT / "target/test-classes/duricare/acceptance/ki002"
        if not jar.is_file() or not classes.is_dir():
            raise RuntimeError("Package and test-compile required")
        helper = self.out / "companion/duricare/acceptance/ki002"
        shutil.copytree(classes, helper)
        fixtures = self.out / "fixtures"
        fixtures.mkdir()
        for name, source in {"test.pdf": "one-page.pdf", "test.docx": "paragraph-table.docx"}.items():
            shutil.copyfile(ROOT / "docs/knowledge-import-001/c0-v2/fixtures" / source, fixtures / name)
        (fixtures / "test.txt").write_text("TEST KI002 synthetic text\nNo agronomic advice.", encoding="utf-8")
        (fixtures / "test.md").write_text("# TEST KI002\nSynthetic **markdown** only.", encoding="utf-8")
        self.docker("image", "inspect", "postgres:17", "eclipse-temurin:17-jre-jammy")
        self.docker("build", "--network", "none", "--pull=false", "-t", self.image, ".", timeout=300)
        self.write("artifact.json", {"jarSha256": digest(jar), "imageId": json.loads(self.docker("image", "inspect", self.image).stdout)[0]["Id"],
                    "companion": {p.relative_to(self.out / "companion").as_posix(): digest(p) for p in helper.rglob("*.class")},
                    "scope": "TEST_CLASSPATH_MODULE_LAUNCHER_NOT_FULL_PRODUCTION_STARTUP"})
        db_pass, pg_pass = secrets.token_hex(32), secrets.token_hex(32)
        self.env = {"KI002_FIXTURE": "TEST_ONLY_KNOWLEDGE_IMPORT_002", "DB_URL": "jdbc:postgresql://127.0.0.1:5432/knowledge_import_test",
                    "DB_SCHEMA": self.schema, "DB_USERNAME": "test_ki002_runtime", "DB_PASSWORD": db_pass,
                    "JWT_SECRET": __import__("base64").b64encode(secrets.token_bytes(48)).decode(), "KI002_STATE": "/state",
                    "KNOWLEDGE_PUBLICATION_API_ENABLED": "false", "KNOWLEDGE_PUBLICATION_WORKER_ENABLED": "false",
                    "KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED": "false", "KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED": "false",
                    "SPRING_JPA_HIBERNATE_DDL_AUTO": "validate", "SPRING_SQL_INIT_MODE": "never", "IOTLAB_ENABLED": "false",
                    "KNOWLEDGE_INGEST_ON_STARTUP": "false", "ADMIN_SEED_ENABLED": "false"}
        private = self.out / "private-pg.env"
        private.write_text("POSTGRES_PASSWORD=" + pg_pass + "\n", encoding="utf-8")
        self.docker("create", "--name", self.pg, "--label", LABEL + "=" + self.nonce, "--network", "none",
                    "--env-file", private, "-v", self.prefix + "-pgdata:/var/lib/postgresql/data", "postgres:17")
        self.created.append(self.pg)
        private.unlink()
        self.docker("start", self.pg)
        for _ in range(60):
            if self.docker("exec", self.pg, "pg_isready", "-U", "postgres", ok=False).returncode == 0:
                break
            time.sleep(1)
        else:
            raise RuntimeError("Fixture PostgreSQL did not become ready")
        sql = f"CREATE ROLE test_ki002_runtime LOGIN PASSWORD '{db_pass}' NOSUPERUSER NOBYPASSRLS NOCREATEROLE NOCREATEDB;\nCREATE DATABASE knowledge_import_test OWNER test_ki002_runtime;\n"
        self.docker("exec", "-i", self.pg, "psql", "-X", "-U", "postgres", "-v", "ON_ERROR_STOP=1", data=sql.encode())
        init = self.prefix + "-init"
        self.docker("create", "--name", init, "--label", LABEL + "=" + self.nonce, "--network", "none", "--user", "root", "--entrypoint", "sh", "-v", self.state + ":/state", self.image,
                    "-c", "chown duricare:duricare /state; chmod 700 /state")
        self.created.append(init)
        self.docker("start", "-a", init)
        self.checked("PG has no external network or published ports", self.owned(self.pg)["HostConfig"]["NetworkMode"] == "none" and not self.owned(self.pg)["HostConfig"]["PortBindings"])

    def container(self, suffix, main, enabled=False, port=8131):
        name = self.prefix + "-" + suffix
        env = dict(self.env, KNOWLEDGE_IMPORT_ENABLED=str(enabled).lower(), KI002_PORT=str(port), SERVER_PORT=str(port), KI002_PEER_PORT="8132")
        if enabled:
            env.update({"KNOWLEDGE_IMPORT_PRIVATE_ROOT": "/state/root-" + str(port),
                        "KNOWLEDGE_IMPORT_ADMISSION_CONNECTION_MODE": "DIRECT", "KNOWLEDGE_IMPORT_ADMISSION_JDBC_URL": env["DB_URL"],
                        "KNOWLEDGE_IMPORT_ADMISSION_USERNAME": env["DB_USERNAME"], "KNOWLEDGE_IMPORT_ADMISSION_PASSWORD": env["DB_PASSWORD"],
                        "KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_FILE": "/state/topology.json", "KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_SHA256": self.topology_hash})
        envfile = self.out / "private-app.env"
        envfile.write_text("".join(k + "=" + v + "\n" for k, v in env.items()), encoding="utf-8")
        try:
            self.docker("create", "--name", name, "--label", LABEL + "=" + self.nonce, "--network", "container:" + self.pg,
                        "--env-file", envfile, "-v", self.state + ":/state", "-v", str(self.out / "companion") + ":/companion:ro",
                        "-v", str(self.out / "fixtures") + ":/fixtures:ro", "--entrypoint", "java", self.image,
                        "-Xmx768m", "-Dloader.path=/companion", "-Dloader.main=duricare.acceptance.ki002." + main,
                        "-cp", "/app/app.jar", "org.springframework.boot.loader.launch.PropertiesLauncher")
        finally:
            envfile.unlink(missing_ok=True)
        self.created.append(name)
        self.owned(name)
        return name

    def command_in_pg_namespace(self, suffix, main, args, port=8131):
        # docker create accepts command arguments only at creation: copy the common exact template.
        name = self.container(suffix, "IdleCompanion", port=port)
        self.docker("start", name)
        try:
            result = self.docker("exec", name, "java", "-Xmx768m", "-Dloader.path=/companion", "-Dloader.main=duricare.acceptance.ki002." + main,
                                 "-cp", "/app/app.jar", "org.springframework.boot.loader.launch.PropertiesLauncher", *args, timeout=300, ok=False)
            (self.out / (suffix + ".log")).write_bytes(result.stdout + result.stderr)
            if result.returncode:
                raise RuntimeError("COMPANION_FAILED: " + suffix + "; inspect synthetic fixture log")
        finally:
            self.docker("stop", "-t", "15", name)

    def copy_state(self, filename):
        # Explicit non-secret allowlist; tokens and private identities never enter reports.
        if filename not in {"model.json", "topology.json", "expansion.json", "inventory.json"} and not filename.startswith("http-"):
            raise RuntimeError("Not a public fixture receipt")
        dest = self.out / filename
        self.docker("cp", self.prefix + "-init:/state/" + filename, dest)
        return json.loads(dest.read_text(encoding="utf-8"))

    def start_app(self, suffix, enabled, port=8131, fail=False):
        name = self.container(suffix, "ImportAcceptanceApplication", enabled, port)
        self.docker("start", name)
        for _ in range(120):
            item = self.owned(name)
            logs = self.docker("logs", name, ok=False).stdout
            if not item["State"]["Running"]:
                (self.out / (suffix + ".log")).write_bytes(logs)
                if fail:
                    self.checked("ON before expansion refuses catalog", b"import_schema_not_ready" in logs)
                    return name
                raise RuntimeError("APP_START_FAILED: " + suffix)
            if b"Started ImportAcceptanceApplication" in logs:
                (self.out / (suffix + ".log")).write_bytes(logs)
                self.checked(suffix + " startup", not fail)
                return name
            time.sleep(1)
        raise RuntimeError("App startup timed out")

    def http(self, phase, port=8131, tag=None):
        self.command_in_pg_namespace("http-" + (tag or phase) + "-" + str(port), "HttpAcceptance", [phase], port)
        self.copy_state("http-" + phase + ".json")
        if tag:
            shutil.copyfile(self.out / ("http-" + phase + ".json"), self.out / ("http-" + tag + ".json"))

    def execute(self):
        try:
            self.provision()
            self.command_in_pg_namespace("model", "FixtureModel", ["model"])
            self.copy_state("model.json")
            self.copy_state("topology.json")
            self.topology_hash = digest(self.out / "topology.json")
            off = self.start_app("off-preexpand", False)
            self.http("off", tag="off-preexpand")
            self.docker("stop", "-t", "30", off)
            self.start_app("on-preexpand", True, fail=True)
            self.command_in_pg_namespace("before-inventory", "FixtureModel", ["inventory"])
            self.checked("Startup did not create import tables", self.copy_state("inventory.json")["importTables"] == 0)
            self.command_in_pg_namespace("expand", "FixtureModel", ["expand"])
            self.checked("Explicit expansion created exactly three tables", self.copy_state("expansion.json")["after"]["importTables"] == 3)
            a = self.start_app("on-a", True)
            b = self.start_app("on-b", True, 8132)
            self.http("on")
            self.docker("stop", "-t", "30", a)
            self.docker("start", a)
            for _ in range(90):
                # An independent HTTP probe is stronger than an old retained startup log.
                r = self.docker("exec", a, "java", "-Dloader.path=/companion", "-Dloader.main=duricare.acceptance.ki002.HttpAcceptance", "-cp", "/app/app.jar", "org.springframework.boot.loader.launch.PropertiesLauncher", "restart", ok=False)
                if r.returncode == 0:
                    break
                time.sleep(1)
            else:
                raise RuntimeError("Restart HTTP readiness failed")
            self.copy_state("http-restart.json")
            self.docker("stop", "-t", "30", a, b)
            off2 = self.start_app("off-postexpand", False)
            self.http("off", tag="off-postexpand")
            self.http("rollback")
            self.docker("stop", "-t", "30", off2)
            self.start_app("on-after-off-save", True)
            self.http("after-rollback")
            self.write("result.json", {"status": "PASS", "scope": "CURRENT_IMAGE_MODULE_LOCAL_ACCEPTANCE", "productionStartup": "NOT RUN",
                       "olderImageRollback": "NOT RUN", "providerCalls": 0, "schema": self.schema, "containers": self.created,
                       "fixtureOnly": True, "volumesRetained": True})
        finally:
            states = []
            for name in reversed(self.created):
                item = self.owned(name)
                if item["State"]["Running"]:
                    self.docker("stop", "-t", "30", name)
                item = self.owned(name)
                states.append({"name": name, "running": item["State"]["Running"], "status": item["State"]["Status"],
                               "networkMode": item["HostConfig"]["NetworkMode"], "privileged": item["HostConfig"]["Privileged"]})
            self.write("final-containers.json", states)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--evidence", required=True, type=Path)
    args = parser.parse_args()
    Run(args.evidence).execute()


if __name__ == "__main__":
    main()
