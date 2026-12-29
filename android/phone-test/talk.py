#!/usr/bin/env python3
"""Two people talk through the phone. The laptop's loudspeaker plays them, the phone listens with its own microphone and
interprets out loud. Everything can be heard in the room.
  talk.py            both people are played
  talk.py me         only the landlord is played: a real person answers in Bengali
"""
import subprocess, sys, time, threading, queue, re, os
D=os.path.dirname(os.path.abspath(__file__)); SAY=f'{D}/say'; P=N='io.github.subhadeeproy3902.speakforme'
ADB=['adb']+(['-s',os.environ['PHONE']] if os.environ.get('PHONE') else []); ME=len(sys.argv)>1 and sys.argv[1]=='me'
A,B='Charon','Puck'         # two men, so the phone's voice (a woman) stands out
SCRIPT=[
 ('a1',A,'നമസ്കാരം. നിങ്ങൾക്ക് എന്താണ് വേണ്ടത്?','Hello. What do you need?'),
 ('b1',B,'নমস্কার। আমি একটা ঘর ভাড়া নিতে চাই। আপনার কাছে কি ঘর আছে?','Hello. I want to rent a room. Do you have one?'),
 ('a2',A,'ഒരു മുറി ഉണ്ട്. വാടക മാസം എണ്ണായിരം രൂപയാണ്. വെള്ളവും കറന്റും അതിൽ പെടും. പക്ഷേ ഭക്ഷണം ഇല്ല, അത് നിങ്ങൾ തന്നെ നോക്കണം.','There is one room. The rent is 8000 rupees a month. Water and electricity are included. But no food, you have to see to that yourself.'),
 ('b2',B,'আট হাজার একটু বেশি। সাত হাজারে দেবেন?','8000 is a bit much. Will you give it for 7000?'),
 ('a3',A,'ശരി, ഏഴായിരം മതി. പക്ഷേ രണ്ട് മാസത്തെ അഡ്വാൻസ് വേണം.','OK, 7000 is enough. But I need two months in advance.'),
 ('b3',B,'ঠিক আছে। আমি অগ্রিম দিয়ে দেব। কিন্তু আমার একটা রসিদ লাগবে, আর চাবিটা কবে পাব সেটা একটু বলবেন?','All right. I will pay the advance. But I need a receipt, and please tell me when I get the key.'),
 ('a4',A,'രസീത് തരാം. താക്കോൽ നാളെ രാവിലെ പത്ത് മണിക്ക് കിട്ടും.','I will give a receipt. You get the key tomorrow at 10 in the morning.'),
 ('b4',B,'ভালো। তাহলে কাল সকালে দেখা হবে। ধন্যবাদ।','Good. Then see you tomorrow morning. Thank you.'),
]
def sh(*a,t=20): return subprocess.run(ADB+list(a),capture_output=True,text=True,timeout=t).stdout.strip()
def pa(*a): return subprocess.run(['pactl',*a],capture_output=True,text=True).stdout
SINK=next((l.split('\t')[1] for l in pa('list','short','sinks').split('\n') if 'Speaker' in l),'@DEFAULT_SINK@'); MUTED='yes' in pa('get-sink-mute',SINK); VOLUME=re.search(r'(\d+)%',pa('get-sink-volume',SINK)); VOLUME=VOLUME[1] if VOLUME else None
def ask(do,a=''): sh('shell',f"am broadcast -f 0x10000000 -n {P}/{N}.Probe --es do {do} --es a '{a}'")
log=queue.Queue(); lines=[]
cat=subprocess.Popen(ADB+['logcat','-T','1','-v','raw','-s','Probe:I'],stdout=subprocess.PIPE,text=True,errors='replace')
def pump():
    for l in cat.stdout: l=l.rstrip('\n'); lines.append((time.time(),l)); log.put(l)
threading.Thread(target=pump,daemon=True).start()
def wait(rx,t):
    end=time.time()+t
    while time.time()<end:
        try: l=log.get(timeout=max(.01,end-time.time()))
        except queue.Empty: return None
        if re.search(rx,l): return l
    return None
before=None
try:
    ask('state'); st=wait(r'^Prefs\(',6) or ''; m=re.search(r'read=(\w+), voice=(\w+).*?aloud=(\w+)',st); before=(m[1].lower(),m[3]) if m else None; print('settings now:',before)
    for n,v,ml,en in SCRIPT:                                    # the voices of the two people, made once
        if os.path.exists(f'{SAY}/{n}.wav') or (ME and n[0]=='b'): continue
        ask('make',f'{n}|{v}|{ml}'); print('  made',wait(rf'^{n}: (\d+ ms|no voice)',50)); wait('^END make',5)
        subprocess.run(ADB+['pull',f'/sdcard/Android/data/{P}/files/{n}.wav',f'{SAY}/{n}.raw.wav'],capture_output=True)
        subprocess.run(['ffmpeg','-v','error','-nostdin','-y','-i',f'{SAY}/{n}.raw.wav','-af','loudnorm=I=-16:TP=-1.5','-ar','48000',f'{SAY}/{n}.wav'])      # all equally loud
    ask('clean'); wait('^END clean',5)
    missing=[n for n,*_ in SCRIPT if not os.path.exists(f'{SAY}/{n}.wav') and not (ME and n[0]=='b')]
    if missing: print('MISSING VOICES',missing); sys.exit(1)
    ask('prefs','read=bn aloud=true'); wait('^END prefs',5); ask('side','both'); wait('^END side',5); ask('go','Talk'); wait('^END go',5); ask('clear'); wait('^END clear',5); time.sleep(.6)
    other=sum('Corked: no' in x for x in pa('list','sink-inputs').split('Sink Input #')[1:])
    if other: print(f'CAREFUL: {other} other sounds are open on the laptop. If they are loud, the phone hears them too.')
    if MUTED: pa('set-sink-mute',SINK,'0'); print('the laptop was muted: its sound is on for this test only')
    pa('set-sink-volume',SINK,'85%')        # as loud as a person at the same table
    if not ME: subprocess.run(['pw-play','--target',SINK,'--volume','0.3',f'{SAY}/{SCRIPT[0][0]}.wav'])       # wakes the laptop's loudspeaker: it starts softly after a rest
    ask('talk',str(300 if ME else 200)); print('listening:',wait(r'PHASE Listening',8)); time.sleep(1.2)
    for n,v,words,en in SCRIPT:
        mine=n[0]=='b'
        if mine and ME: print('   >>> your turn: answer in Bengali')
        else:
            print(f'{"B" if mine else "A"}: {words}   ({en})',flush=True)
            subprocess.run(['pw-play','--target',SINK,'--volume','0.85',f'{SAY}/{n}.wav'])
        if wait(r'PHASE Speaking',60 if mine and ME else 14) is None: print('   the phone said nothing'); continue
        wait(r'PHASE Listening',40)
        while wait(r'PHASE Speaking',.9): wait(r'PHASE Listening',30)          # it had more to say
    time.sleep(1.5); ask('listen','off'); wait('^END talk',10); time.sleep(.5)
finally:
    if VOLUME: pa('set-sink-volume',SINK,VOLUME+'%')
    if MUTED: pa('set-sink-mute',SINK,'1')
    for f in ('talk.trace','talk.pcm'): subprocess.run(ADB+['pull',f'/sdcard/Android/data/{P}/files/{f}',f'{D}/{f}'],capture_output=True)
    if before: ask('prefs',f'read={before[0]} aloud={before[1]}'); wait('^END prefs',5)
    time.sleep(.5); cat.terminate(); open(f'{D}/talk-log{"-me" if ME else ""}.txt','w').write('\n'.join(l for _,l in lines))
print('written',len(lines),'lines')
