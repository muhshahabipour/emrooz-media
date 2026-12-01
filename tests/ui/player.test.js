'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
let engine={};try{engine=require('../../app/src/main/assets/player-controls.js');}catch(e){if(e.code!=='MODULE_NOT_FOUND')throw e;}
function fixture(){
 const calls=[],p={state:'paused',position:30,duration:100,getState(){return this.state;},getPosition(){return this.position;},getDuration(){return this.duration;},play(){calls.push(['play']);this.state='playing';},pause(){calls.push(['pause']);this.state='paused';},seek(n){calls.push(['seek',n]);this.position=n;},setControls(value){calls.push(['controls',value]);},getCaptionsList(){return [{label:'Off'},{label:'فارسی',id:'https://private.invalid/never-return'}];},getCurrentCaptions(){return 0;},setCurrentCaptions(index){calls.push(['captions',index]);},getAudioTracks(){return [{name:'Original'},{name:'فارسی'}];},getCurrentAudioTrack(){return 0;},setCurrentAudioTrack(index){calls.push(['audio',index]);},getQualityLevels(){return [{label:'1080p'},{label:'720p'}];},getCurrentQuality(){return 0;},setCurrentQuality(index){calls.push(['quality',index]);},setPlaybackRate(n){calls.push(['rate',n]);}};
 const win={document:{querySelector(){return {id:'player'};}},jwplayer(id){calls.push(['resolve',id]);return p;}};
 return {p,win,calls};
}
test('player commands wait for ready, return a visible error and never silently succeed',()=>{
 assert.equal(typeof engine.execute,'function');
 const r=engine.execute({document:{querySelector(){return null;}}},{action:'play'});
 assert.equal(r.ok,false);assert.equal(r.code,'not-ready');
 const f=fixture();f.p.play=()=>{throw new Error('private URL must not escape');};
 const failed=engine.execute(f.win,{action:'play'});assert.equal(failed.ok,false);assert.equal(failed.code,'command-failed');assert.doesNotMatch(JSON.stringify(failed),/private/);
});
test('native controls address actual player id; play, pause and bounded seeks execute',()=>{
 const f=fixture();assert.equal(engine.execute(f.win,{action:'toggle'}).ok,true);assert.equal(f.p.state,'playing');
 engine.execute(f.win,{action:'toggle'});assert.equal(f.p.state,'paused');
 engine.execute(f.win,{action:'seekBy',seconds:-100});assert.equal(f.p.position,0);
 engine.execute(f.win,{action:'seekTo',seconds:150});assert.equal(f.p.position,100);
 assert.ok(f.calls.some(c=>c[0]==='resolve'&&c[1]==='player'));
});
test('optional control API errors do not break timeline and basic command readiness',()=>{
 const f=fixture();f.p.setControls=()=>{throw new Error('optional');};f.p.getAudioTracks=()=>{throw new Error('not supported');};
 const r=engine.execute(f.win,{action:'status'});assert.equal(r.ok,true);assert.equal(r.ready,true);assert.equal(r.position,30);assert.equal(r.duration,100);assert.equal(r.capabilities.audio,false);assert.equal(r.capabilities.play,true);
});
test('menus return only labels and indices; setters validate current lists and real methods',()=>{
 const f=fixture();for(const kind of ['captions','audio','quality']){
  const menu=engine.execute(f.win,{action:'menu',kind});assert.equal(menu.ok,true);assert.equal(menu.items.length,2);assert.doesNotMatch(JSON.stringify(menu),/private.invalid/);
  assert.equal(engine.execute(f.win,{action:'select',kind,index:1}).ok,true);assert.ok(f.calls.some(c=>c[0]===kind&&c[1]===1));
  assert.equal(engine.execute(f.win,{action:'select',kind,index:9}).ok,false);
 }
 assert.equal(engine.execute(f.win,{action:'rate',rate:1.5}).ok,true);assert.ok(f.calls.some(c=>c[0]==='rate'&&c[1]===1.5));
 assert.equal(engine.execute(f.win,{action:'rate',rate:99}).ok,false);
});
test('loading or stale engine never enables controls, nonfinite times cannot reach seek',()=>{
 const f=fixture();f.p.state='setup';assert.equal(engine.execute(f.win,{action:'status'}).ready,false);
 f.p.state='playing';f.p.duration=Infinity;assert.equal(engine.execute(f.win,{action:'seekTo',seconds:30}).ok,false);
 assert.equal(engine.execute(f.win,{action:'seekTo',seconds:NaN}).ok,false);
});

test('buffering playback can be paused instead of receiving another play command',()=>{
 const f=fixture();f.p.state='buffering';const result=engine.execute(f.win,{action:'toggle'});
 assert.equal(result.ok,true);assert.equal(f.p.state,'paused');assert.ok(f.calls.some(c=>c[0]==='pause'));
});
test('partially initialized player cannot hide site controls before native commands exist',()=>{
 const f=fixture();delete f.p.pause;
 const result=engine.execute(f.win,{action:'status'});
 assert.equal(result.ready,false);assert.ok(!f.calls.some(c=>c[0]==='controls'&&c[1]===false));
});

test('play remains available before the timeline works and the site controls stay visible',()=>{
 const f=fixture();f.p.getPosition=()=>{throw new Error('setup incomplete');};
 const result=engine.execute(f.win,{action:'status'});
 assert.equal(result.ready,true);assert.equal(result.capabilities.play,true);
 assert.equal(result.capabilities.seek,false);assert.equal(result.nativeControls,false);
 assert.ok(!f.calls.some(c=>c[0]==='controls'&&c[1]===false));
 assert.equal(engine.execute(f.win,{action:'play'}).ok,true);
});

test('site controls remain available during startup and are only changed on handoff',()=>{
 const f=fixture();f.p.state='idle';
 assert.equal(engine.execute(f.win,{action:'status'}).nativeControls,false);
 f.p.state='buffering';
 assert.equal(engine.execute(f.win,{action:'status'}).nativeControls,false);
 engine.execute(f.win,{action:'play'});
 assert.equal(engine.execute(f.win,{action:'status'}).nativeControls,true);
 assert.equal(engine.execute(f.win,{action:'status'}).nativeControls,true);
 f.p.state='buffering';
 assert.equal(engine.execute(f.win,{action:'status'}).nativeControls,false);
 assert.deepEqual(f.calls.filter(c=>c[0]==='controls'),[['controls',false],['controls',true]]);
});

test('a stalled playing status gives the site its controls back',()=>{
 const f=fixture();
 f.p.state='playing';
 assert.equal(engine.execute(f.win,{action:'status'}).nativeControls,true);
 assert.equal(engine.execute(f.win,{action:'status',keepSiteControls:true}).nativeControls,false);
 assert.deepEqual(f.calls.filter(c=>c[0]==='controls'),[['controls',false],['controls',true]]);
});

test('media errors report network and format separately without leaking URLs',()=>{
 const f=fixture();
 const video={error:{code:2,message:'https://private.invalid/video'}};
 f.win.document.querySelector=()=>({id:'player',querySelector:()=>video});
 assert.deepEqual(engine.execute(f.win,{action:'status'}),{ok:false,ready:false,code:'media-network'});
 video.error.code=4;
 assert.deepEqual(engine.execute(f.win,{action:'status'}),{ok:false,ready:false,code:'media-format'});
});
