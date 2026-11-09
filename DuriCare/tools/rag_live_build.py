"""Build only the controlled companion against the accepted immutable JAR.

No dependency download, application rebuild, production Dockerfile or Compose.
Output must be new. Tests/fake providers are not in worker-control.jar.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import zipfile

MAIN_SHA = 'e45b58a64f8f13a13411d15206d38e4430226c073be732a12b2782cce4900c11'
OLD_SHA = '0817acbab65dbd2fef039050f75a83a6c9e6c66c3d5cafbaf744d1235ac629ba'


def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def build(main, out, base, old=None):
    main, out = Path(main).resolve(), Path(out).resolve()
    assert sha(main) == MAIN_SHA and not out.exists(), 'Exact accepted JAR and new output required'
    assert re.fullmatch(r'sha256:[a-f0-9]{64}', base), 'Pinned runtime base digest required'
    out.mkdir(parents=True)
    classes, libs, helper = out/'main-classes', out/'lib', out/'helper-classes'
    for p in (classes, libs, helper):
        p.mkdir()
    with zipfile.ZipFile(main) as z:
        for n in z.namelist():
            if n.endswith('/'):
                continue
            if n.startswith('BOOT-INF/classes/'):
                p = classes/n[len('BOOT-INF/classes/'):]
            elif n.startswith('BOOT-INF/lib/') and n.endswith('.jar'):
                p = libs/Path(n).name
            elif n == 'META-INF/spring.factories':
                p = classes/n
            else:
                continue
            assert p.resolve().is_relative_to(out)
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_bytes(z.read(n))
    sources = sorted((Path(__file__).parent/'live_runtime').glob('*.java'))
    resources = sorted(p for p in (Path(__file__).parent/'live_runtime/META-INF').rglob('*') if p.is_file())
    inputs={p.relative_to(Path(__file__).parent/'live_runtime').as_posix():sha(p) for p in sources+resources}
    (out/'build-inputs.json').write_text(json.dumps(inputs,indent=2)+'\n',encoding='utf8')
    cp = str(classes)+os.pathsep+str(libs/'*')
    env = os.environ.copy()
    env['JAVA_TOOL_OPTIONS'] = '-Dfile.encoding=UTF-8'
    r = subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-proc:none', '-cp', cp, '-d', str(helper), *map(str, sources)], env=env, capture_output=True)
    (out/'compile.log').write_bytes(r.stdout+r.stderr)
    assert r.returncode == 0, 'Compilation failed; retained compile.log'
    assert all(sha(p)==inputs[p.name] for p in sources),'Source changed during compilation'
    bundle = out/'worker-control.jar'
    with zipfile.ZipFile(bundle, 'w', zipfile.ZIP_DEFLATED) as z:
        for p in sorted(helper.rglob('*')):
            z.write(p, p.relative_to(helper).as_posix()+('/' if p.is_dir() else ''))
        for p in resources:
            z.write(p, p.relative_to(Path(__file__).parent/'live_runtime').as_posix())
    images = []
    for label, jar, expected in [('accepted', main, MAIN_SHA)]+([('rollback', Path(old).resolve(), OLD_SHA)] if old else []):
        assert sha(jar) == expected
        context = out/label
        context.mkdir()
        shutil.copyfile(jar, context/'app.jar')
        shutil.copyfile(bundle, context/'worker-control.jar')
        (context/'Dockerfile').write_text('FROM eclipse-temurin@'+base+'\nWORKDIR /app\nCOPY app.jar worker-control.jar /app/\nUSER 10001:10001\nENTRYPOINT ["java","-Xms64m","-Xmx384m","-Dloader.path=/app/worker-control.jar","-Dloader.main=ctu.project.DuriCare.knowledge.governance.LiveRuntime","-cp","/app/app.jar","org.springframework.boot.loader.launch.PropertiesLauncher"]\n', encoding='utf8')
        r = subprocess.run(['docker', '--context', 'desktop-linux', 'build', '--network=none', '--pull=false', '--iidfile', str(context/'image.id'), str(context)], capture_output=True, timeout=300)
        (context/'build.log').write_bytes(r.stdout+r.stderr)
        assert r.returncode == 0, 'Local image build failed; logs retained'
        image = (context/'image.id').read_text().strip()
        assert re.fullmatch(r'sha256:[a-f0-9]{64}', image)
        images.append(dict(label=label, imageId=image, appJarSha256=sha(jar), helperJarSha256=sha(bundle)))
    assert all(sha(p)==inputs[p.relative_to(Path(__file__).parent/'live_runtime').as_posix()] for p in sources+resources),'Source changed during image build'
    manifest = dict(runtimeBaseDigest=base, sources=[dict(path=p.name, sha256=inputs[p.name]) for p in sources], images=images, mocksIncluded=False)
    (out/'artifacts.json').write_text(json.dumps(manifest, indent=2)+'\n', encoding='utf8')
    print(json.dumps(manifest))
    return manifest


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--main-jar', required=True)
    p.add_argument('--old-jar')
    p.add_argument('--output', required=True)
    p.add_argument('--base-digest', required=True)
    a = p.parse_args()
    build(a.main_jar, a.output, a.base_digest, a.old_jar)
