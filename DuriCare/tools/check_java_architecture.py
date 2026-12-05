#!/usr/bin/env python3
"""Dependency-free delta guard. Syntactic Java scanner, not a Java type resolver.
Run: python tools/check_java_architecture.py [--self-test]
Compiler, Spring/DB fixtures, and manual reflection/API review remain required.
"""
from pathlib import Path
import hashlib
import json
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
TOKEN = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*[\s\S]*?\*/')


def mask(source):
    return TOKEN.sub(lambda m: re.sub(r'[^\n]', ' ', m.group()), source)


def inspect(source, boundaries=True):
    text = mask(source)
    package = re.search(r'\bpackage\s+([\w.]+)\s*;', text)
    result = []
    if not package:
        return [('PACKAGE_MISSING', '')]
    package = package.group(1)
    if package != package.lower():
        result.append(('PACKAGE_CASE', package))
    for match in re.finditer(r'^\s*import\s+(?:static\s+)?([\w.*]+)\s*;', text, re.M):
        target = match.group(1)
        if '*' in target:
            result.append(('WILDCARD_IMPORT', target))
        if boundaries and '.dto' in package and any(part in target for part in ('.repository.', '.controller.')):
            result.append(('DTO_DEPENDENCY', target))
        if boundaries and '.port' in package and '.repository.' in target:
            result.append(('PORT_REPOSITORY', target))
        if boundaries and '.controller' in package and '.repository.' in target:
            result.append(('CONTROLLER_REPOSITORY', target))
        if boundaries and '.controller' in package and '.controller.' in target and target.endswith('Controller'):
            result.append(('CONTROLLER_DEPENDENCY', target))
    for line in text.splitlines():
        if '\t' in line:
            result.append(('TAB_OUTSIDE_LITERAL', ''))
        if line.rstrip() != line:
            # Masked comments/literals create spaces, so whitespace uses original below.
            pass
    literals = [(m.start(), m.end()) for m in TOKEN.finditer(source) if m.group().startswith(('\"', "'"))]
    offset = 0
    for line in source.splitlines(keepends=True):
        content = line.rstrip('\r\n')
        if content.rstrip() != content:
            trailing = offset + len(content.rstrip())
            if not any(start <= trailing < end for start, end in literals):
                result.append(('TRAILING_WHITESPACE', ''))
        offset += len(line)
    return sorted(set(result))


def self_test():
    fixtures = [
        ('valid DTO', 'package example.dto; import java.util.List; record A(List<String> a) {}', set()),
        ('DTO rejects persistence', 'package example.dto;\nimport example.repository.Items;\nclass A {}', {'DTO_DEPENDENCY'}),
        ('DTO rejects controller', 'package example.dto;\nimport example.controller.Items;\nclass A {}', {'DTO_DEPENDENCY'}),
        ('controller rejects repository', 'package example.controller;\nimport example.repository.Items;\nclass A {}', {'CONTROLLER_REPOSITORY'}),
        ('controller rejects controller', 'package example.controller;\nimport example.controller.OtherController;\nclass A {}', {'CONTROLLER_DEPENDENCY'}),
        ('port rejects repository result', 'package example.port;\nimport example.repository.Store.Row;\ninterface A {}', {'PORT_REPOSITORY'}),
        ('wildcard rejected', 'package example.service;\nimport java.util.*;\nclass A {}', {'WILDCARD_IMPORT'}),
        ('uppercase package rejected', 'package example.Service; class A {}', {'PACKAGE_CASE'}),
        ('trailing whitespace rejected', 'package example.service; class A {}  ', {'TRAILING_WHITESPACE'}),
        ('literal trailing bytes preserved', 'package example.service; class A {String s=\"\"\"\nSQL  \n\"\"\";}', set()),
        ('tab rejected', 'package example.service;\n\tclass A {}', {'TAB_OUTSIDE_LITERAL'}),
        ('comments and strings ignored', 'package example.dto; /* import x.repository.Bad; */ class A {String s="import x.repository.Bad;";}', set()),
    ]
    for name, source, expected in fixtures:
        actual = {code for code, _ in inspect(source)}
        assert actual == expected, (name, actual, expected)
    print(json.dumps({'selfTest': 'PASS', 'fixtures': len(fixtures)}))


def main():
    if '--self-test' in sys.argv:
        self_test()
        return
    exceptions = json.loads((ROOT / 'docs/architecture/ARCHITECTURE-EXCEPTIONS.json').read_text(encoding='utf-8'))
    allowed = {(r['path'], r['rule'], r['target']) for r in exceptions['adviceBindings']}
    failures, used, long_lines = [], set(), []
    files = sorted((ROOT / 'src').glob('**/*.java'))
    for path in files:
        relative = path.relative_to(ROOT).as_posix()
        source = path.read_text(encoding='utf-8')
        for rule, target in inspect(source, relative.startswith('src/main/java/')):
            key = (relative, rule, target)
            if key in allowed:
                used.add(key)
            else:
                failures.append({'path': relative, 'rule': rule, 'target': target})
        text = mask(source)
        for number, (original, masked) in enumerate(zip(source.splitlines(), text.splitlines()), 1):
            if len(original) <= 120:
                continue
            kind = 'literal/comment' if len(masked.rstrip()) <= 120 else 'import/qualified-name' if original.lstrip().startswith('import ') or re.search(r'\b(?:org|java|jakarta|com|tools|io)\.', original) else 'manual-review'
            long_lines.append({'path': relative, 'line': number, 'kind': kind,
                               'sha256': hashlib.sha256(original.encode('utf-8')).hexdigest()})
    stale = allowed - used
    # An exception must disappear together with its old dependency.
    for path, rule, target in sorted(stale):
        failures.append({'path': path, 'rule': 'STALE_EXCEPTION', 'target': target})
    print(json.dumps({'status': 'FAIL' if failures else 'PASS', 'files': len(files),
                      'failures': failures, 'explicitAdviceBindings': len(used),
                      'lineLengthReview': long_lines,
                      'limits': 'Syntactic import checks only; not cycle, reflection, DTO serialization or runtime proof.'}, indent=2))
    raise SystemExit(bool(failures))


if __name__ == '__main__':
    main()
