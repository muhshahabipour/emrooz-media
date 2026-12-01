#!/usr/bin/env python3
"""Check unconditional native player-chrome API references against minSdk.
Uses compiled production bytecode and the official SDK API history, not mocks.
"""
import argparse,struct,xml.etree.ElementTree as ET
from pathlib import Path

def method_refs(data):
    if data[:4]!=b'\xca\xfe\xba\xbe':raise ValueError('Not a Java class')
    pos=10;count=struct.unpack_from('>H',data,8)[0];pool=[None]*count;i=1
    def u2(offset):return struct.unpack_from('>H',data,offset)[0]
    while i<count:
        tag=data[pos];pos+=1
        if tag==1:
            n=u2(pos);pos+=2;pool[i]=(tag,data[pos:pos+n].decode('utf-8','replace'));pos+=n
        elif tag in (7,8,16,19,20):pool[i]=(tag,u2(pos));pos+=2
        elif tag in (9,10,11,12,17,18):pool[i]=(tag,u2(pos),u2(pos+2));pos+=4
        elif tag in (3,4):pos+=4
        elif tag in (5,6):pos+=8;i+=1
        elif tag==15:pos+=3
        else:raise ValueError('Unknown constant pool tag '+str(tag))
        i+=1
    for item in pool:
        if item and item[0] in (10,11):
            owner=pool[pool[item[1]][1]][1];nt=pool[item[2]]
            yield owner,pool[nt[1]][1]+pool[nt[2]][1]

def main():
    p=argparse.ArgumentParser();p.add_argument('--classes',type=Path,required=True);p.add_argument('--api-history',type=Path,required=True);p.add_argument('--include-auth',action='store_true');p.add_argument('--min-sdk',type=int,default=26);a=p.parse_args()
    classes={el.attrib['name']:el for el in ET.parse(a.api_history).getroot().findall('class')}
    def since(owner,method,seen=None):
        seen=set() if seen is None else seen
        if owner in seen:return None
        seen.add(owner);el=classes.get(owner)
        if el is None:return None
        for m in el.findall('method'):
            if m.attrib['name']==method:return max(int(el.attrib.get('since',1)),int(m.attrib.get('since',el.attrib.get('since',1))))
        if method.startswith('<init>'):return None
        values=[since(v.attrib['name'],method,seen) for v in list(el.findall('extends'))+list(el.findall('implements'))]
        values=[v for v in values if v is not None]
        return min(values) if values else None
    files=list(a.classes.rglob('PlayerChrome*.class'))
    if a.include_auth:files+=list(a.classes.rglob('AuthActivity*.class'))
    if not files:raise SystemExit('No compiled production player chrome found')
    incompatible=set();checked=0
    for file in files:
        for owner,method in method_refs(file.read_bytes()):
            if not owner.startswith('android/'):continue
            api=since(owner,method)
            if api is not None:
                checked+=1
                if api>a.min_sdk:incompatible.add((owner,method,api))
    if incompatible:
        for owner,method,api in sorted(incompatible):print(f'UNSUPPORTED on API {a.min_sdk}: {owner}.{method} requires API {api}')
        raise SystemExit(1)
    print(f'Native UI API compatibility: {checked} compiled Android method references support API {a.min_sdk}')
if __name__=='__main__':main()
