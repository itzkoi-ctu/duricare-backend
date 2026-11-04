"""Generate SQL Editor transports from canonical reviewed SQL, without a database."""
from pathlib import Path

root=Path(__file__).resolve().parents[2]
dest=root/'src/main/resources/db'
for name in ['knowledge-publication-worker','governed-evidence-expand']:
    canonical=(dest/(name+'.sql')).read_text(encoding='utf-8').replace('\r\n','\n')
    assert canonical.count('\nBEGIN;\n')==1 and canonical.endswith('COMMIT;\n')
    payload=canonical[canonical.index('BEGIN;')+6:canonical.rindex('COMMIT;')].strip()
    assert '$duricare_transport_payload$' not in payload
    assert '$duricare_transport$' not in payload
    sql='''-- Generated SQL Editor transport; original guards/bodies remain in the payload.
-- Replace __SCHEMA__ only with a verified schema. Separate migration authorization required.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='60s';
DO $duricare_transport$
BEGIN
 EXECUTE replace($duricare_transport_payload$'''+payload+'''$duricare_transport_payload$,chr(13)||chr(10),chr(10));
END
$duricare_transport$;
COMMIT;
'''
    (dest/(name+'-apply.sql')).write_text(sql,encoding='utf-8',newline='\n')
print('Generated LF/CRLF SQL Editor transports with transaction-local catalog context')
