#!/usr/bin/env python3
"""Offline RR-1 export preparation. Never connects to a database or reads credentials."""
import argparse, hashlib, json, re
from pathlib import Path

KEYS={'sourceGuard','tables','columns','constraints','indexes','triggers','functions','policies','sourceTables','sourcePolicies','sourceAcls','policyRoles','schemaAcl','tableAcl'}
def identifier(value):
    if not re.fullmatch(r'[a-z_][a-z0-9_]{0,62}',value):
        raise ValueError('IDENTIFIER_INVALID')
    return value
def unique(pairs):
    result={}
    for key,value in pairs:
        if key in result: raise ValueError('DUPLICATE_JSON_KEY')
        result[key]=value
    return result
def write_new(path,data):
    with path.open('xb') as stream: stream.write(data)
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    commands=parser.add_subparsers(dest='mode',required=True)
    query=commands.add_parser('query',help='write read-only metadata SQL; does not execute it')
    query.add_argument('--schema',required=True,type=identifier)
    query.add_argument('--output',required=True,type=Path)
    wrap=commands.add_parser('wrap',help='wrap reviewed catalog output; does not grant approval')
    wrap.add_argument('--schema',required=True,type=identifier)
    wrap.add_argument('--database',required=True,type=identifier)
    wrap.add_argument('--legacy-role',required=True,type=identifier)
    wrap.add_argument('--catalog',required=True,type=Path)
    wrap.add_argument('--output',required=True,type=Path)
    args=parser.parse_args()
    if args.mode=='query':
        resource=Path(__file__).resolve().parents[1]/'src/main/resources/db/iotlab-sample-source-catalog.sql'
        sql=resource.read_text(encoding='utf-8').replace('__APP_SCHEMA__',args.schema)
        data=("BEGIN READ ONLY;\nSET LOCAL search_path=pg_catalog;\nSET LOCAL statement_timeout='5s';\n"+sql+'\nCOMMIT;\n').encode('utf-8')
    else:
        if args.catalog.stat().st_size>131072: raise ValueError('CATALOG_TOO_LARGE')
        raw=args.catalog.read_text(encoding='utf-8').replace(args.schema+'.','__APP_SCHEMA__.')
        catalog=json.loads(raw,object_pairs_hook=unique)
        if not isinstance(catalog,dict) or set(catalog)!=KEYS: raise ValueError('CATALOG_FIELDS_INVALID')
        if any(not catalog[key] for key in KEYS): raise ValueError('CATALOG_INCOMPLETE')
        roles=catalog['policyRoles']
        if not isinstance(roles,list) or len(roles)!=2 or any(not isinstance(row,list) or len(row)!=2 or row[1]!=[args.legacy_role] for row in roles):
            raise ValueError('LEGACY_POLICY_ROLE_MISMATCH')
        proof={'format':'RR-1','schema':args.schema,'database':args.database,'legacyRole':args.legacy_role,'catalog':catalog}
        data=(json.dumps(proof,ensure_ascii=False,sort_keys=True,separators=(',',':'))+'\n').encode('utf-8')
        if len(data)>131072: raise ValueError('PROOF_TOO_LARGE')
    write_new(args.output,data)
    print(json.dumps({'status':'OFFLINE_OUTPUT_CREATED_NOT_APPROVED','mode':args.mode,'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data),'databaseCalls':0}))
if __name__=='__main__':
    try: main()
    except (OSError,ValueError,KeyError,TypeError): raise SystemExit('RR_PROOF_REFUSED; no database call; output not overwritten')
