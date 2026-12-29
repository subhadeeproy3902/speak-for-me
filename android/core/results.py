# Prints what the tests found, in short.
import xml.etree.ElementTree as E,glob,sys
for f in sorted(glob.glob(sys.argv[1] if len(sys.argv)>1 else 'core/build/test-results/test/*.xml')):
    r=E.parse(f).getroot(); print(r.get('name').split('.')[-1]+':', r.get('tests'),'tests,', int(r.get('failures'))+int(r.get('errors')),'failed,', r.get('time'),'s')
    for c in r.findall('testcase'):
        for x in c.findall('failure'): print('  FAILED',c.get('name'),'\n   ','\n    '.join(x.text.split('\n')[:1]+[l.strip() for l in x.text.split('\n') if 'Test.kt' in l][:4]))
    o=(r.findtext('system-out') or '').strip()
    if o: print('  ',o.replace('\n','\n   ')[:900])
