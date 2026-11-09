"""Generate a NEW synthetic packet; no provider/cache/retained-fixture access."""
from pathlib import Path
import argparse,json,hashlib,uuid

def encode(value):return json.dumps(value,ensure_ascii=False,separators=(',',':'),allow_nan=False).encode('utf8')
def sha(value):return hashlib.sha256(value).hexdigest()
def identity(value):return str(uuid.uuid5(uuid.NAMESPACE_URL,'duricare:TEST:RAG-EVAL:'+value))
def vector(value):return dict(vector=value,vectorHash=sha(encode(value)))

def generate(out):
 out=Path(out).resolve();assert not out.exists(),'New output required; never overwrite a frozen split'
 out.mkdir(parents=True)
 fp=sha(b'TEST-synthetic\nTEST-fixed-1\n3\nCOSINE')
 model=dict(id='TEST-synthetic',revision='TEST-fixed-1',dimension=3,distance='COSINE',provenance='DETERMINISTIC_SYNTHETIC_NOT_PROVIDER',fingerprint=fp)
 chunks=[];questions=[];assignments={}
 for group,split in [('train','TRAINING'),('calibration','CALIBRATION'),('held-out','HELD_OUT')]:
  source=identity(group+':source');revision=identity(group+':revision')
  specs=[('high-similarity','GOVERNED','ACTIVE','D',[10,1,0],'IRRIGATION',None),('high-tier','GOVERNED','ACTIVE','A',[8,6,0],'IRRIGATION',None),
   ('pending','GOVERNED','PENDING','A',[1,0,0],'IRRIGATION',None),('revoked','GOVERNED','REVOKED','A',[1,0,0],'IRRIGATION',None),
   ('superseded','GOVERNED','SUPERSEDED','A',[1,0,0],'IRRIGATION',None),('stale','GOVERNED','STALE','A',[1,0,0],'IRRIGATION',None),
   ('malformed','GOVERNED','MALFORMED','A',[1,0,0],'IRRIGATION',None),('legacy','LEGACY','ACTIVE','UNKNOWN',[9,3,0],'IRRIGATION',None),
   ('stage','GOVERNED','ACTIVE','B',[5,1,0],'GENERAL','RA_HOA'),('null-stage','GOVERNED','ACTIVE','C',[4,1,0],'GENERAL',None)]
  for name,origin,state,tier,v,topic,stage in specs:
   content='TEST synthetic '+group+' '+name+'. No agricultural claim.'
   chunks.append(dict(id='TEST-'+group+'-'+name,sourceId=source,revisionId=revision,chunkId=identity(group+':'+name),locator='TEST section '+name,
    content=content,contentHash=sha(content.encode('utf8')),title='TEST synthetic source '+group,classification='SYNTHETIC',license='CC0-1.0 synthetic fixture authored for this task',
    disclosure='Artificial vectors and technical tiers; no expert labels or provider provenance',topic=topic,stage=stage,tier=tier,origin=origin,state=state,modelFingerprint=fp,**vector(v)))
  for name,topic,stage in [('irrigation','IRRIGATION',None),('general','GENERAL','RA_HOA'),('null-filters',None,None),('empty','FERTILIZATION',None)]:
   qid='TEST-Q-'+group+'-'+name
   questions.append(dict(id=qid,question='TEST exact synthetic '+group+' '+name+' query',family='TEST-family-'+group,sourceIds=[source],revisionIds=[revision],
    topic=topic,stage=stage,scope=dict(role='ADMIN_OFFLINE_GLOBAL',farmId=None,zoneCode=None),answerability='NO_ANSWER_FIXTURE' if name=='empty' else 'ANSWERABLE_FIXTURE',conflict='NONE',labelStatus='UNLABELED',**vector([1,0,0])))
   assignments[qid]=split
 files={
  'corpus.json':dict(format='DURI-EVAL-CORPUS-1',classification='SYNTHETIC_FUNCTIONAL',license='CC0-1.0',disclosure='Not curated agricultural knowledge; no professional acceptance.',model=model,chunks=chunks),
  'questions.json':dict(format='DURI-EVAL-QUESTIONS-1',items=questions),
  'splits.json':dict(format='DURI-EVAL-SPLIT-1',status='FROZEN_SYNTHETIC_NO_TUNING',assignments=assignments),
  'gold.json':dict(format='DURI-EVAL-GOLD-1',status='UNLABELED',reviews=[],approvalReference=None),
  'protocol.json':dict(format='DURI-EVAL-PROTOCOL-1',revision='RAG-EVAL-001-PROPOSAL-1',status='PROPOSED',approvalReference=None,backendBase='bacbff3d09136f4a0ee600a8ac23d0989ff9601b',
    candidates=8,returns=3,similarityWeight=.7,tierWeight=.3,tierWeights=dict(A=1.0,B=.9,C=.85,D=.5,E=.6,UNKNOWN=.5),minFinalScore=0,k=3,maxCalls=4,maxPoints=64,labelPolicy='UNLABELED_NO_QUALITY_SCORES',timing='NOT_MEASURED')}
 hashes={}
 for name,value in files.items():
  data=json.dumps(value,indent=2,ensure_ascii=False,allow_nan=False).encode('utf8')+b'\n';(out/name).write_bytes(data);hashes[name]=sha(data)
 (out/'freeze.json').write_bytes(json.dumps(dict(format='DURI-EVAL-FREEZE-1',files=hashes),indent=2).encode('utf8')+b'\n')
 return hashes

if __name__=='__main__':
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output',required=True);a=p.parse_args();generate(a.output);print('New SYNTHETIC_FUNCTIONAL packet frozen; quality UNLABELED / NOT_GRANTED')
