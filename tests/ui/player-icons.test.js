const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
// Protect the approved icon contract: a native substitute must not replace the
// actual Lucide vectors used by the reviewed player screen.
const root=path.resolve(__dirname,'../..');
const icons=require(path.join(root,'app/src/main/assets/lucide.min.js')).icons;
const names={back:'ArrowLeft',rewind:'RotateCcw',forward:'RotateCw',play:'Play',pause:'Pause',captions:'Captions',settings:'Settings',cursor:'MousePointer2',check:'Check',download:'Download'};
for(const [action,name] of Object.entries(names))test('Android '+action+' preserves approved '+name+' vector',()=>{
 const file=path.join(root,'app/src/main/res/drawable/player_'+action+'.xml');assert.ok(fs.existsSync(file),'Approved native vector missing: '+action);
 const xml=fs.readFileSync(file,'utf8');
 for(const [tag,a] of icons[name][2])if(tag==='path')assert.ok(xml.includes(a.d),'Native icon changed the reviewed path for '+action);
 assert.match(xml,/android:viewportWidth="24"/);assert.match(xml,/android:viewportHeight="24"/);
 const manifest=JSON.parse(fs.readFileSync(path.join(root,'app/src/main/assets/player-icons.json'),'utf8'));
 assert.deepEqual(manifest[action],icons[name],action+' must retain complete icon geometry, including non-path shapes');
});
test('native play polygon retains complete coordinate pairs',()=>{
 const xml=fs.readFileSync(path.join(root,'app/src/main/res/drawable/player_play.xml'),'utf8');
 assert.ok(xml.includes('M6,3 L20,12 L6,21 L6,3 Z'),'Play triangle must have four complete coordinate pairs');
});
test('caption and pause rounded corners preserve the original circular arcs',()=>{
 const caption=fs.readFileSync(path.join(root,'app/src/main/res/drawable/player_captions.xml'),'utf8');
 const pause=fs.readFileSync(path.join(root,'app/src/main/res/drawable/player_pause.xml'),'utf8');
 assert.ok(caption.includes('A2,2 0 0,1'),'Captions must retain the reviewed rounded rectangle, not a quadratic approximation');
 assert.ok(pause.includes('A1,1 0 0,1'),'Pause retains original corner radius');
});
