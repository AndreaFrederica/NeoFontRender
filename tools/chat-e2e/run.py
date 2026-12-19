import json, os, pathlib, shutil, subprocess, sys, zipfile
P=pathlib.Path
repo=P(__file__).resolve().parents[2]
root=repo/'build/e2e'
loader, tag=sys.argv[1:3]
shift=os.environ.get('REVO_QA_BASELINE','0')
old=root/loader
q=root/'chat-qa'/tag
q.mkdir(parents=True)
a=json.loads((old/'java-args.json').read_text())
jdk=P(a[0]).parent
mods=q/'mods'; mods.mkdir(); (q/'classes').mkdir(); (q/'config').mkdir()
(q/'config/neofontrender.toml').write_text('[font]\nbaselineShift = '+str(float(shift))+'\n[rendering]\nengine = "'+(sys.argv[3] if len(sys.argv)>3 else 'cosmic')+'"\n')
otl=loader=='otl'
b='build/otl/libs' if otl else 'build/libs'
mui=repo/('gradle/modularui-otl' if otl else 'external/ModularUI')/b/'modularui-3.4.0.jar'
for f in [*old.glob('mods/+Fugue*.jar'),*old.glob('mods/scalar*.jar'),repo/b/'neofontrender-0.9.0.jar',repo/'addons/ui-enhancements'/b/'neofontrender-ui-enhancements-0.9.0.jar',mui]: shutil.copy2(f,mods)
forge=next((P.home()/'.gradle/caches/modules-2/files-2.1/top.outlands/outlands/2026.12.05').rglob('*-srg.jar'))
cp=os.pathsep.join(map(str,[forge,*mods.glob('*.jar'),a[a.index('-cp')+1]]))
subprocess.run([jdk/'javac.exe','-encoding','UTF-8','-proc:none','-cp',cp,'-d',q/'classes',P(__file__).with_name('ChatQA.java')],check=True)
subprocess.run([jdk/'jar.exe','--create','--file',mods/'chat-qa.jar','-C',q/'classes','.'],check=True)
with zipfile.ZipFile(mods/'chat-qa.jar','a') as z:
 for directory in ('assets/','assets/minecraft/','assets/minecraft/lang/'): z.writestr(directory,b'')
 for lang in ('zh_cn','en_us','zh_CN','en_US'):
  z.writestr('assets/minecraft/lang/'+lang+'.lang','geiger.title=盖革计数器\ngeiger.chunkRad=当前区块辐射:\ngeiger.envRad=环境总辐射量:\ngeiger.recievedRad=总接收辐射：\ngeiger.playerRad=玩家辐射:\ngeiger.playerRes=辐射抗性:\n')
(q/'options.txt').write_text('lang:zh_cn\nguiScale:2\nsoundCategory_master:0.0\npauseOnLostFocus:false\nmaxFps:60\nrenderDistance:3\n')
for key,val in [('gameDir',str(q)),('width','1280'),('height','672')]:a[a.index('--'+key)+1]=val
a.insert(1,'-Drevo.ui.chat.trace=true')
with (q/'console.log').open('wb') as log:
 subprocess.run(a,cwd=q,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW,timeout=240,check=True)
log=(q/'console.log').read_bytes()
assert b'CHAT-QA PASS' in log and (q/'chat.png').exists(),q
assert log.count(b' first-draw') >= 6, 'Not all six lines submitted for drawing'
print('PASS',q)
