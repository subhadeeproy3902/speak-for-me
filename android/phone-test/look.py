#!/usr/bin/env python3
"""look.py <file.trace>: finds every break in the voice. PLAY lines are exactly what went to the loudspeaker, Them/Me lines what Google sent, with the times of the phone."""
import sys,re,json,base64,array,wave,os
def ints(b): a=array.array('h'); a.frombytes(b[:len(b)//2*2]); return a
for path in sys.argv[1:]:
    came={'Me':[],'Them':[]}; play=[]; notes=[]
    for t,k,w in re.findall(r'^(\d+)\t(Me|Them|NOTE|PLAY)\t(.*?)\n(?=\d+\t(?:Me|Them|NOTE|PLAY)\t|\Z)',open(path,errors='replace').read(),re.S|re.M):
        t=int(t)
        if k=='PLAY': r,dry,b=w.split(' ',2); play.append((t,int(r),int(dry),ints(base64.b64decode(b))))
        elif k=='NOTE': notes.append((t,w))
        elif w.startswith('{'):
            for p in (((json.loads(w).get('serverContent') or {}).get('modelTurn') or {}).get('parts') or []):
                d=(p.get('inlineData') or {}).get('data')
                if d: came[k].append((t,ints(base64.b64decode(d))))
    print('=====',os.path.basename(path))
    for k,v in came.items():
        if not v: continue
        # the arrival: is a piece later than the sound before it lasts?
        late=[b[0]-a[0]-len(a[1])/24 for a,b in zip(v,v[1:]) if b[0]-a[0]<3000]; clicks=sum(1 for a,b in zip(v,v[1:]) if abs(b[1][0]-a[1][-1])>2500)
        big=[x for x in late if x>60]; print(f'{k}: {len(v)} pieces of {len(v[0][1])/24:.0f} ms, {len(big)} came more than 60 ms late (worst {max(late or [0]):.0f} ms), {clicks} hard joints between pieces in what Google sent')
    # what was played: one voice = writes that follow each other
    voices=[]
    for x in play:
        if voices and x[0]-voices[-1][-1][0]<1500: voices[-1].append(x)
        else: voices.append([x])
    for v in voices:
        rate=v[0][1]; clock=v[0][0]; holes=[]; jumps=0; clip=0; last=0; n=0
        for t,r,dry,a in v:
            if t>clock+15: holes.append((round(t-clock),abs(last)));                    # the loudspeaker had nothing left
            clock=max(clock,t)+len(a)*1000/rate; n+=len(a)
            jumps+=sum(1 for p,q in zip([last]+list(a),a) if abs(q-p)>9000); clip+=sum(1 for q in a if abs(q)>=32700); last=a[-1] if len(a) else last
        print(f'voice at {v[0][0]/1000:.1f} s: {n/rate:.2f} s, holes (ms, how loud it broke off): {holes or "none"}, clicks {jumps}, cut-off peaks {clip}, ran dry by Android {v[-1][2]-v[0][2]}')
    if play:
        w=wave.open(path.rsplit('.',1)[0]+'-played.wav','w'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(24000); clock=play[0][0]
        for t,r,dry,a in play:
            if t>clock+15: w.writeframes(bytes(2*int(min(3000,t-clock)*24)))
            clock=max(clock,t)+len(a)*1000/r; w.writeframes(a.tobytes())
        w.close()
