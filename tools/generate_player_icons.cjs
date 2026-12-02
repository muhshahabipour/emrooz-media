// Native Android vectors are generated from the exact bundled Lucide registry.
// Do not redraw player icons independently from the reviewed UI.
const fs=require('node:fs'),path=require('node:path');
const root=path.resolve(__dirname,'..'),assets=path.join(root,'app/src/main/assets');
const icons=require(path.join(assets,'lucide.min.js')).icons;
const names={back:'ArrowLeft',rewind:'RotateCcw',forward:'RotateCw',play:'Play',pause:'Pause',captions:'Captions',settings:'Settings',previous_episode:'SkipBack',next_episode:'SkipForward',cursor:'MousePointer2',check:'Check',download:'Download'};
function shape(tag,a){
 if(tag==='path')return a.d;
 if(tag==='line')return `M${a.x1},${a.y1} L${a.x2},${a.y2}`;
 if(tag==='polygon'||tag==='polyline'){const n=a.points.trim().split(/[\s,]+/);if(n.length%2)throw new Error('Incomplete polygon point');const pairs=[];for(let i=0;i<n.length;i+=2)pairs.push(n[i]+','+n[i+1]);return 'M'+pairs.join(' L')+(tag==='polygon'?' Z':'');}
 if(tag==='circle'){const x=+a.cx,y=+a.cy,r=+a.r;return `M${x-r},${y} a${r},${r} 0 1,0 ${r*2},0 a${r},${r} 0 1,0 ${-r*2},0`;}
 if(tag==='rect'){const x=+a.x,y=+a.y,w=+a.width,h=+a.height,rx=+(a.rx||0),ry=+(a.ry||a.rx||0);return `M${x+rx},${y} H${x+w-rx} A${rx},${ry} 0 0,1 ${x+w},${y+ry} V${y+h-ry} A${rx},${ry} 0 0,1 ${x+w-rx},${y+h} H${x+rx} A${rx},${ry} 0 0,1 ${x},${y+h-ry} V${y+ry} A${rx},${ry} 0 0,1 ${x+rx},${y} Z`;}
 throw new Error('Unsupported approved icon shape: '+tag);
}
const manifest={};
for(const [action,name]of Object.entries(names)){
 const data=icons[name];manifest[action]=data;
 const filled=action==='play'||action==='pause'||action==='cursor';
 const paths=data[2].map(([tag,a])=>'    <path android:pathData="'+shape(tag,a)+'" android:fillColor="'+(filled?'#FFEFF2EA':'#00000000')+'" android:strokeColor="#FFEFF2EA" android:strokeWidth="2" android:strokeLineCap="round" android:strokeLineJoin="round" />').join('\n');
 const xml='<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="29dp" android:height="29dp" android:viewportWidth="24" android:viewportHeight="24">\n'+paths+'\n</vector>\n';
 fs.writeFileSync(path.join(root,'app/src/main/res/drawable/player_'+action+'.xml'),xml);
 if(action==='cursor')fs.writeFileSync(path.join(root,'app/src/main/res/drawable/player_cursor_outline.xml'),xml.replace('android:strokeWidth="2"','android:strokeWidth="4.5"'));
}
fs.writeFileSync(path.join(assets,'player-icons.json'),JSON.stringify(manifest));
console.log('Generated shared Lucide vectors for player, pointer, selection and notifications.');
