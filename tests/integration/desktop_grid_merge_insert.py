"""Verify insertion through a merge, or empty-row removal with --remove-row."""
import ctypes,json,os,select,shutil,subprocess,tempfile,time,sys
from pathlib import Path
root=Path(__file__).resolve().parents[2]; reports=root/'test-reports'; reports.mkdir(exist_ok=True)
if subprocess.check_output(['stat','-f','-c','%T',str(reports)],text=True).strip() == 'tmpfs': raise RuntimeError('test-reports must not be on tmpfs')
remove_row='--remove-row' in sys.argv
insert_column='--insert-column' in sys.argv
work=Path(tempfile.mkdtemp(prefix='desktop-grid-remove-' if remove_row else 'desktop-grid-insert-',dir=reports)); data=work/'data/PicTsumu'; images=data/'images'; images.mkdir(parents=True)
trace=reports/(work.name+'.log')
def log(message):
 line=time.strftime('%Y-%m-%dT%H:%M:%S%z')+' '+message
 print(line,flush=True)
 with trace.open('a') as output: output.write(line+'\n');output.flush();os.fsync(output.fileno())
log('START work='+str(work))
a=images/'20261116-120000-1'; b=images/'20261116-120000-2'; shutil.copy(root/'tests/fixtures/rgb8-adam7.png',a);shutil.copy(a,b)
table={'revision':0,'columns':2,'rows':3,'cells':[{'x':0,'y':0,'imageFile':str(a),'sourceSize':{'width':19,'height':13}},{'x':1,'y':2,'imageFile':str(b),'sourceSize':{'width':19,'height':13}}], 'merges':[{'left':0,'top':0,'right':0,'bottom':1,'restore':{'x':0,'y':0}}]}
if remove_row: table['merges']=[]
if insert_column:
 table={'revision':0,'columns':3,'rows':2,'cells':[{'x':0,'y':0,'imageFile':str(a),'sourceSize':{'width':19,'height':13}},{'x':2,'y':1,'imageFile':str(b),'sourceSize':{'width':19,'height':13}}], 'merges':[{'left':0,'top':0,'right':1,'bottom':0,'restore':{'x':0,'y':0}}]}
(data/'project.json').write_text(json.dumps({'version':1,'table':table}))
r,w=os.pipe(); xvfb=subprocess.Popen(['Xvfb','-displayfd',str(w),'-screen','0','1024x768x24','-nolisten','tcp'],pass_fds=(w,),stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL);os.close(w)
if not select.select([r],[],[],10)[0]: raise Exception('no display')
env=os.environ.copy();env.update(DISPLAY=':'+os.read(r,32).decode().strip(),XDG_DATA_HOME=str(work/'data'));env.pop('PICTSUMU_ENGINE_CLI',None);os.close(r)
x=ctypes.CDLL('libX11.so.6');t=ctypes.CDLL('libXtst.so.6');x.XOpenDisplay.argtypes=[ctypes.c_char_p];x.XOpenDisplay.restype=ctypes.c_void_p;x.XFlush.argtypes=[ctypes.c_void_p];t.XTestFakeMotionEvent.argtypes=[ctypes.c_void_p,ctypes.c_int,ctypes.c_int,ctypes.c_int,ctypes.c_ulong];t.XTestFakeButtonEvent.argtypes=[ctypes.c_void_p,ctypes.c_uint,ctypes.c_int,ctypes.c_ulong];d=x.XOpenDisplay(env['DISPLAY'].encode())
def click(px,py):
 t.XTestFakeMotionEvent(d,-1,px,py,0);t.XTestFakeButtonEvent(d,1,1,0);t.XTestFakeButtonEvent(d,1,0,0);x.XFlush(d)
app=subprocess.Popen([str(root/'appJvm/build/compose/binaries/main/app/PicTsumu/bin/PicTsumu')],env=env,cwd='/',stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
success=False
try:
 time.sleep(5);click(445,72);time.sleep(2);log('TABLE_OPENED')
 t.XTestFakeMotionEvent(d,-1,260,418,0);t.XTestFakeButtonEvent(d,1,1,0);x.XFlush(d);time.sleep(1);t.XTestFakeButtonEvent(d,1,0,0);x.XFlush(d);time.sleep(1)
 subprocess.run(['import','-window','root',str(reports/(work.name+'-menu.png'))],env=env,check=True,timeout=10);log('MENU_OPENED')
 click(260,369 if insert_column else 394 if remove_row else 320)
 deadline=time.monotonic()+15
 while time.monotonic()<deadline:
  saved=json.loads((data/'project.json').read_text())['table']
  if (saved['columns']==4 if insert_column else saved['rows']==(2 if remove_row else 4)): break
  time.sleep(.1)
 if insert_column:
  assert saved['columns']==4 and saved['merges'][0]['right']==2, saved
  assert {(c['x'],c['y']) for c in saved['cells']}=={(0,0),(3,1)}, saved
 else:
  assert saved['rows']==(2 if remove_row else 4), saved
  if not remove_row: assert saved['merges'][0]['bottom']==2, saved
  assert {(c['x'],c['y']) for c in saved['cells']}=={(0,0),(1,1 if remove_row else 3)}, saved
 assert a.read_bytes()==b.read_bytes()==(root/'tests/fixtures/rgb8-adam7.png').read_bytes()
 time.sleep(1)
 subprocess.run(['import','-window','root',str(reports/(work.name+'-after.png'))],env=env,check=True,timeout=10)
 log('PASS: column insertion expanded merge and shifted image' if insert_column else 'PASS: empty row removed and image shifted' if remove_row else 'PASS: insertion expanded merge and shifted image')
 success=True
finally:
 app.kill();app.wait();xvfb.terminate();xvfb.wait()
 if success: shutil.rmtree(work)
 else: log('FAILED; preserved work='+str(work))
