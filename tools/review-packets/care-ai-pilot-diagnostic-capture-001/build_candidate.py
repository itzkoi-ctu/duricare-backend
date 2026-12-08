"""Derive offline-only recovery candidate. Does not stage or execute a live operator."""
import difflib
import hashlib
import json
from pathlib import Path

root = Path(__file__).resolve().parent
original = root.parent / 'care-ai-check-pilot-r2-20261208/pilot_runtime.py'
raw = original.read_bytes()
source = raw.decode().replace('\r\n', '\n')
candidate = source.replace('argparse,datetime,fcntl,hashlib', 'argparse,datetime,hashlib')
candidate = candidate.replace("ROOT=pathlib.Path('/opt/duricare/care-ai-check-pilot-r2-20261208')",
    "from diagnostic_capture import before_restore\nROOT=pathlib.Path(__file__).resolve().parent/'NOT_LIVE_BOUND'")
start = candidate.index('def run(')
end = candidate.index('\ndef containers()', start)
candidate = candidate[:start] + '''def run(args,timeout=15,data=None):
 raise RuntimeError('UNBOUND_OFFLINE_CANDIDATE_NO_COMMAND_EXECUTION')
''' + candidate[end:]
needle = " validate_env(before,current,True)\n save('window-state.json'"
replacement = """ validate_env(before,current,True)
 # Capture while the exact ON container still exists; failure never blocks OFF.
 try:before_restore(ROOT,b)
 except Exception:pass
 save('window-state.json'"""
assert candidate.count(needle) == 1
candidate = candidate.replace(needle, replacement)
start = candidate.index('def open_window():')
candidate = candidate[:start] + '''def open_window():
 raise RuntimeError('UNBOUND_OFFLINE_CANDIDATE_NO_WINDOW')

def main():
 print('{"status":"UNBOUND_OFFLINE_CANDIDATE_NOT_AUTHORIZED_FOR_LIVE"}')
 raise SystemExit(2)
if __name__=='__main__':main()
'''
(root / 'pilot_runtime_candidate.py').write_text(candidate, encoding='utf-8', newline='\n')
(root / 'candidate.patch').write_text(''.join(difflib.unified_diff(source.splitlines(True),
    candidate.splitlines(True), fromfile='R2/pilot_runtime.py',
    tofile='offline/pilot_runtime_candidate.py')), encoding='utf-8')
(root / 'DERIVATION.json').write_text(json.dumps({'originalPath':str(original),
    'originalSha256':hashlib.sha256(raw).hexdigest(), 'liveExecutionEnabled':False,
    'newPilotContractCreated':False, 'newProposalIdCreated':False}, indent=2))
print('OFFLINE_CANDIDATE_GENERATED')
