"""Render the reviewed explicit SQL template. Never connects to a database."""
import argparse,hashlib,re
from pathlib import Path

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--app-schema',required=True);p.add_argument('--ai-schema',required=True);p.add_argument('--owner',required=True);p.add_argument('--output',type=Path,required=True)
    a=p.parse_args()
    for value in (a.app_schema,a.ai_schema,a.owner):
        if not re.fullmatch(r'[a-z_][a-z0-9_]{0,62}',value):raise SystemExit('Uninventoried/unsupported identifier; no SQL rendered')
    if a.app_schema==a.ai_schema:raise SystemExit('AI schema must be separate from existing application schema')
    source=Path(__file__).resolve().parents[1]/'src/main/resources/db/knowledge-import-ai-expand.sql'
    sql=source.read_text(encoding='utf-8').replace('__AI_SCHEMA__',a.ai_schema).replace('__APP_SCHEMA__',a.app_schema).replace('__OWNER__',a.owner)
    if a.output.exists():raise SystemExit('Preserve existing output; choose a new review artifact path')
    a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_bytes(sql.encode('utf-8'))
    print('RENDERED_FOR_REVIEW_ONLY sha256='+hashlib.sha256(a.output.read_bytes()).hexdigest())

if __name__=='__main__':main()
