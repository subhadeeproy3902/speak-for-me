#!/usr/bin/env python3
"""Reads the log of talk.py: what was heard and said, and, from the loudness at the phone's own microphone, how long after the last word the phone's voice was really heard."""
import re, sys
L=open(sys.argv[1]).read().split('\n'); loud=''; first=last=n=0; ph=[]; line={}; net=[]
for l in L:
    if m:=re.match(r'LOUD (\d+) (\d+) (\d+)$',l): first,last,n=map(int,m.groups()); continue
    if m:=re.match(r'LOUD ([A-Z]+)$',l): loud+=m[1]; continue
    if m:=re.match(r'(\d+) PHASE (\w+)(.*)$',l): ph.append((int(m[1]),m[2],m[3].strip()))
    if m:=re.match(r'(\d+) LINE (\d+) (\w+) voice=(\w+) live=(\w+) waited=(\w+) \| (.*?) \| (.*?) \| ?(.*)$',l): line[int(m[2])]=(int(m[1]),m[3],m[4],m[6],m[7],m[8],m[9])
    if re.search(r'TROUBLE|^DATA|^line |connect|setupComplete|closed|hang up|voice (begins|pauses)|Complete',l): net.append(l[:170])
step=(last-first)/max(1,n-1); db=[(ord(c)-65)*3 for c in loud]; at=lambda i:first+i*step
floor=sorted(db)[len(db)//5] if db else 0; print(f'{n} pieces of sound, one every {step:.2f} ms, the room is at {floor} dB, the loudest {max(db) if db else 0} dB')
for i,(t,p,to) in enumerate(ph):
    if p!='Speaking': continue
    end=next((x for x,q,_ in ph[i+1:] if q!='Speaking'),last); k=min(len(db)-1,max(0,int((t-first)/step))); e=min(len(db)-1,int((end-first)/step))
    a=next((j for j in range(k,min(len(db),k+60)) if db[j]>=floor+12),None); z=next((j for j in range(k-1,0,-1) if db[j]>=floor+12),None); q=next((j for j in range(e,k,-1) if db[j]>=floor+12),None)
    v=db[k:e]; h=db[max(0,(z or 0)-60):(z or 0)+1]; hole=run=0
    for x in db[(a or k):(q or e)]: run=run+1 if x<floor+12 else 0; hole=max(hole,run)
    print(f'{t/1000:6.1f} s speaks {to:8} heard {(at(a)-at(z)) if a and z else -1:5.0f} ms after the last word, for {(end-t)/1000:.1f} s, longest silence inside {hole*step:.0f} ms, listens again {end-at(q) if q else -1:.0f} ms after its last sound, at {max(v) if v else 0} dB (the person before: {max(h) if h else 0} dB)')
print()
for i,(t,who,v,w,h,s,m) in sorted(line.items()): print(f'{i} {who}: {h}\n     => {s}{"   (back: "+m+")" if m else ""}\n     voice {v}, waited {w} ms')
if len(sys.argv)>2: print('\n'.join(net))
