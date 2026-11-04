"""Derive the read-only query from the reviewed baseline, never from a database."""
from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[2]
source=root/'docs/knowledge-publication/catalog-query.sql.txt'
b=source.read_bytes().replace(b'\r\n',b'\n')
assert hashlib.sha256(b).hexdigest()=='c816af1125b9f7a20e91463de994261a1a22d3e98d2f0f8113ac937d8c393c0a','Baseline catalog query drift'
s=b.decode('utf8');assert s.count('p.proname,p.prosrc,')==1
s=s.replace('p.proname,p.prosrc,','p.proname,replace(p.prosrc,chr(13)||chr(10),chr(10)),').replace("'kp_canonical','kp_guard','kp_coherent'",'__FUNCTIONS__')
(root/'src/main/resources/db/publication-catalog-readonly.sql').write_text(s,encoding='utf8',newline='\n')
print('Generated read-only LF/CRLF-equivalent catalog projection from pinned baseline')
