'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const UI = require('../../app/src/main/assets/ui.js');

test('text and URL boundaries prevent HTML and remote asset injection', () => {
  assert.equal(UI.escapeHtml('<img onerror="x">\'&'), '&lt;img onerror=&quot;x&quot;&gt;&#39;&amp;');
  for (const url of ['javascript:alert(1)', 'data:image/png,hi', 'http://example.com/x', '//evil.test/a']) assert.equal(UI.imageUrl(url), '');
  assert.equal(UI.imageUrl('https://images.test/a?x=1&y=2'), '/image?url=https%3A%2F%2Fimages.test%2Fa%3Fx%3D1%26y%3D2');
  assert.equal(UI.safePageUrl('/archive/films/'), '/archive/films/');
  assert.equal(UI.safePageUrl('javascript:alert(1)'), '');
});

test('source type alone selects native stream or queue operation', () => {
  for (const kind of ['download','subtitle','audio']) assert.equal(UI.sourceAction({kind,ref:'opaque'}), 'download');
  assert.equal(UI.sourceAction({kind:'stream',ref:'opaque'}), 'play');
  assert.equal(UI.sourceAction({kind:'stream'}), null);
  assert.equal(UI.sourceAction({kind:'other',ref:'opaque'}), null);
});

test('playback colour only accepts inert site colours',()=>{
 assert.equal(UI.safeSourceColor('rgb(41, 128, 185)'),'rgb(41,128,185)');
 assert.equal(UI.safeSourceColor('#D68910'),'#d68910');
 for(const c of ['url(https://bad.test)','red;position:fixed','rgb(999,0,0)','rgba(0,0,0,0)'])assert.equal(UI.safeSourceColor(c),'');
});

test('playback uses the app accent and only dims a watched source',()=>{
 assert.equal(UI.sourceWatched({color:'rgb(41,128,185)'}),false);
 assert.equal(UI.sourceWatched({color:'rgb(33,102,148)'}),false);
 assert.equal(UI.sourceWatched({color:'#d68910'}),false);
 assert.equal(UI.sourceWatched({watched:true}),true);
 assert.equal(UI.sourceWatched({watched:false,color:'rgb(33,102,148)'}),false);
});

test('forms serialize actual values, omit unchecked and optional files; only selected submitter', () => {
  const fields = [
    {name:'email',type:'email'}, {name:'body',type:'textarea'},
    {name:'off',type:'checkbox'}, {name:'on',type:'checkbox'},
    {name:'radio',type:'radio'}, {name:'radio',type:'radio'},
    {name:'avatar',type:'file'}, {name:'unused',type:'file'},
    {name:'send',type:'submit',value:'post'}, {name:'preview',type:'submit',value:'preview'}
  ];
  const controls=[{value:'a@b.test'},{value:'<safe>'},{value:'yes',checked:false},{value:'yes',checked:true},{value:'a',checked:false},{value:'b',checked:true},{},{},{},{}];
  const values=UI.serializeFields(fields,controls,{avatar:{fileRef:'opaque-file',name:'not-sent'}},8);
  assert.deepEqual({...values},{email:'a@b.test',body:'<safe>',on:'yes',radio:'b',avatar:'opaque-file',send:'post'});
  assert.equal(UI.serializeFields(fields,controls,{},9).preview, 'preview');
  assert.equal('send' in UI.serializeFields(fields,controls,{},9), false);
});

test('bridge correlates out-of-order responses and ignores unknown/duplicate ids', async () => {
  const sent=[];
  const client=UI.createClient(s=>sent.push(JSON.parse(s)),{timeout:1000});
  const a=client.request('page',{url:'/a'}), b=client.request('page',{url:'/b'});
  assert.notEqual(sent[0].id,sent[1].id);
  assert.equal(client.receive({id:'unknown',ok:true}),false);
  client.receive({id:sent[1].id,ok:true,data:{title:'B'}});
  client.receive({id:sent[0].id,ok:true,data:{title:'A'}});
  assert.equal((await a).title,'A'); assert.equal((await b).title,'B');
  assert.equal(client.receive({id:sent[0].id,ok:true}),false);
});

test('bridge failures and timeouts reject without reporting success', async () => {
  const sent=[];const client=UI.createClient(s=>sent.push(JSON.parse(s)),{timeout:15});
  const a=client.request('submit',{});client.receive({id:sent[0].id,ok:false,error:'Denied',authRequired:true,externalUrl:'https://official.test/a'});
  await assert.rejects(a,e=>e.message==='Denied'&&e.authRequired&&e.externalUrl==='https://official.test/a');
  await assert.rejects(client.request('page',{}), /زمان/);
});

test('navigation gate suppresses stale success and stale errors; back history preserves focus', () => {
  const nav=UI.createNavigation(); const a=nav.begin(),b=nav.begin();
  assert.equal(nav.current(a),false);assert.equal(nav.current(b),true);
  assert.equal(nav.back(),null);
  nav.push({url:'/',focus:'home'});nav.push({url:'/film',focus:'source-2'});
  assert.deepEqual(nav.back(),{url:'/film',focus:'source-2'});
  assert.deepEqual(nav.back(),{url:'/',focus:'home'});
  assert.equal(nav.back(),null);
});

test('named submitter fallback works without SubmitEvent.submitter', () => {
  const clicked={dataset:{submitIndex:'3'}};
  assert.equal(UI.chosenSubmitter({},clicked),clicked);
  const native={dataset:{submitIndex:'4'}};
  assert.equal(UI.chosenSubmitter({submitter:native},clicked),native);
  assert.equal(UI.chosenSubmitter({},undefined),null);
});

test('downloads poll only while visible and ignore responses after leaving', async () => {
  let resolveRead,scheduled,cleared=0;const results=[];const errors=[];
  const poller=UI.createViewPoller(()=>new Promise(resolve=>{resolveRead=resolve;}), value=>results.push(value), error=>errors.push(error), {schedule:callback=>{scheduled=callback;return 1;},cancel:()=>cleared++});
  poller.start();resolveRead({jobs:[]});await Promise.resolve();await Promise.resolve();
  assert.deepEqual(results,[{jobs:[]}]);assert.equal(typeof scheduled,'function');
  scheduled();poller.stop();resolveRead({jobs:[{id:1,state:'done'}]});await Promise.resolve();await Promise.resolve();
  assert.equal(results.length,1);assert.equal(errors.length,0);assert.ok(cleared>0);
});

test('restarted downloads polling ignores older concurrent responses', async () => {
  const pending=[],values=[];const poller=UI.createViewPoller(()=>new Promise(resolve=>pending.push(resolve)),value=>values.push(value),()=>{}, {schedule:()=>1,cancel:()=>{}});
  poller.start();poller.start();pending[1]({jobs:[{id:2}]});await Promise.resolve();pending[0]({jobs:[{id:1}]});await Promise.resolve();
  assert.deepEqual(values,[{jobs:[{id:2}]}]);poller.stop();
});

function mounted() {
  const events={},sent=[];
  function element() {
    let html='',text='';
    return Object.defineProperties({className:'',dataset:{},scrollTop:0,matches(){return false;},setAttribute(){},removeAttribute(){},querySelectorAll(){return [];},querySelector(){return null;},focus(){},scrollIntoView(){}}, {
      innerHTML:{get:()=>html,set:value=>{html=value;text='';}},textContent:{get:()=>text,set:value=>{text=value;html='';}}
    });
  }
  const nodes={content:element(),status:element(),'primary-nav':element(),'settings-nav':element(),'session-actions':element(),'search-query':element()};
  const railClasses=new Set();
  nodes['tv-rail']={contains:()=>false,classList:{
    contains:name=>railClasses.has(name),
    toggle:(name,on)=>{if(on)railClasses.add(name);else railClasses.delete(name);},
    remove:name=>railClasses.delete(name)
  }};
  const doc={getElementById:id=>nodes[id]||null,querySelectorAll:()=>[],addEventListener:(name,handler)=>{events[name]=handler;},activeElement:{dataset:{focus:'old-focus'}}};
  const win={document:doc,RoozNative:{request:message=>sent.push(JSON.parse(message))}};
  UI.mount(win);
  assert.equal(win.RoozApp.ready,true);
  function click(dataset) {
    const button={dataset,type:'button',disabled:false,matches:()=>false,closest:()=>button};events.click({target:button});
  }
  async function receive(index,data,extra) { win.RoozApp.receive(Object.assign({id:sent[index].id,ok:true,data},extra));await Promise.resolve();await Promise.resolve(); }
  return {win,nodes,sent,click,receive,events};
}

test('mounted navigation renders escaped DTOs, suppresses stale pages and restores history on Back', async () => {
  const app=mounted();assert.equal(app.sent[0].action,'page');assert.equal(app.sent[0].url,'/');
  await app.receive(0,{title:'Home',url:'/'});
  app.click({action:'page',url:'/first'});app.click({action:'page',url:'/second'});
  await app.receive(2,{title:'<Newest>',url:'/second'});
  await app.receive(1,{title:'Stale page',url:'/first'});
  assert.match(app.nodes.content.innerHTML,/&lt;Newest&gt;/);assert.doesNotMatch(app.nodes.content.innerHTML,/Stale page/);
  assert.equal(app.win.RoozApp.back(),true);assert.equal(app.sent[3].url,'/');
  await app.receive(3,{title:'Home',url:'/'});assert.equal(app.win.RoozApp.back(),false);
});

test('navigation shows content-specific skeletons and never a top loading banner',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 assert.match(app.nodes.content.innerHTML,/data-loading-view="home"/);
 assert.doesNotMatch(app.nodes.status.className,/visible|loading/);
 await app.receive(0,{url:'/',title:'Loaded home'});
 for(const [url,kind] of [['/post/film/42/','film'],['/post/series/43/','series'],['/archive/category/new-films/2/','list'],['/user/watchlist/','watchlist'],['/archive/advancedSearch/','form']]){
  app.click({action:'page',url});const i=app.sent.length-1;
  assert.ok(app.nodes.content.innerHTML.includes('data-loading-view="'+kind+'"'));
  assert.doesNotMatch(app.nodes.content.innerHTML,/<button|<input/,'skeletons are not remote focus targets');
  assert.doesNotMatch(app.nodes.status.className,/visible|loading/);
  await app.receive(i,{url,title:'Loaded '+kind});
  assert.doesNotMatch(app.nodes.content.innerHTML,/data-loading-view/);
 }
});

test('stale responses cannot dismiss a newer skeleton and errors restore the last real page',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Last real page'});
 app.click({action:'page',url:'/post/film/1/'});app.click({action:'page',url:'/post/series/2/'});
 await app.receive(1,{url:'/post/film/1/',detail:{title:'Stale'}});
 assert.match(app.nodes.content.innerHTML,/data-loading-view="series"/);
 await app.receive(2,null,{ok:false,error:'Connection failed'});
 assert.match(app.nodes.content.innerHTML,/Last real page/);assert.doesNotMatch(app.nodes.content.innerHTML,/data-loading-view/);
 assert.match(app.nodes.status.innerHTML,/Connection failed/);
});

test('Back cancels a pending skeleton and restores content without accepting its late response',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home ready'});
 app.click({action:'page',url:'/post/film/8/'});
 assert.equal(app.win.RoozApp.back(),true);assert.match(app.nodes.content.innerHTML,/Home ready/);
 await app.receive(1,{url:'/post/film/8/',detail:{title:'Late detail'}});
 assert.doesNotMatch(app.nodes.content.innerHTML,/Late detail|data-loading-view/);
});

test('list mutations keep existing content and do not add a global loading banner',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',cards:[{id:'42',kind:'film',title:'Keep this row',url:'/post/film/42/',catalog:true}]});
 app.click({action:'card-toggle',itemId:'42',state:'favorite',focus:'latest-film-42-favorite'});
 assert.match(app.nodes.content.innerHTML,/Keep this row/);assert.doesNotMatch(app.nodes.status.className,/visible|loading/);
 await app.receive(1,{url:'/',title:'Updated'});
});

test('mounted mutations use item identifiers and cannot overwrite later navigation', async () => {
  const app=mounted();await app.receive(0,{title:'Film',url:'/post/film',detail:{id:'real-film-id',title:'Film',watch:{watch:false}},sources:[]});
  app.click({action:'toggle',state:'watch',focus:'watch-watch'});
  assert.deepEqual({action:app.sent[1].action,itemId:app.sent[1].itemId,state:app.sent[1].state,pageUrl:app.sent[1].pageUrl},{action:'toggle',itemId:'real-film-id',state:'watch',pageUrl:'/post/film'});
  assert.notEqual(app.sent[1].id,'real-film-id');
  app.click({action:'page',url:'/archive/films'});await app.receive(2,{title:'Archive',url:'/archive/films'});
  await app.receive(1,{title:'Late mutation',url:'/post/film'});
  assert.match(app.nodes.content.innerHTML,/Archive/);assert.doesNotMatch(app.nodes.content.innerHTML,/Late mutation/);
});

test('mounted source buttons send only opaque refs with exact native action', async () => {
  const app=mounted();await app.receive(0,{url:'/',title:'Sources',sources:[{kind:'stream',ref:'stream-ref',label:'Watch'},{kind:'subtitle',ref:'subtitle-ref',label:'Subtitle'}]});
  app.click({action:'source',source:'0'});assert.equal(app.sent[1].action,'play');assert.equal(app.sent[1].ref,'stream-ref');assert.equal('url' in app.sent[1],false);
  await app.receive(1,{opened:true});
  app.click({action:'source',source:'1'});assert.equal(app.sent[2].action,'download');assert.equal(app.sent[2].ref,'subtitle-ref');
  await app.receive(2,{queued:true});assert.match(app.nodes.status.innerHTML,/صف دانلود/);assert.doesNotMatch(app.nodes.status.innerHTML,/کامل شد/);
});

test('series starts at the selected season and retains the app playback accent',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 app.nodes['source-results']={innerHTML:''};
 await app.receive(0,{url:'/post/series/8/',detail:{kind:'series',title:'Many seasons'},seasons:[{id:'1',label:'فصل اول'},{id:'26',label:'فصل بیست و ششم',selected:true}],sources:[
  {kind:'stream',ref:'one',season:'1',quality:'DVDRip',episode:'1',label:'قسمت ۰۱'},
  {kind:'stream',ref:'latest',season:'26',quality:'WEBRip 1080p',episode:'2',label:'قسمت ۰۲',color:'rgb(41,128,185)'}]});
 assert.match(app.nodes.content.innerHTML,/value="26" selected/);
 assert.doesNotMatch(app.nodes.content.innerHTML,/data-source-color/);
 assert.doesNotMatch(app.nodes.content.innerHTML,/source-watched/);
 assert.doesNotMatch(app.nodes.content.innerHTML,/data-source="0"/);
 app.events.change({target:{dataset:{filter:'season'},value:'1'}});
 assert.match(app.nodes['source-results'].innerHTML,/data-source="0"/);
 assert.doesNotMatch(app.nodes['source-results'].innerHTML,/data-source="1"/);
});

test('series versions retain download, subtitle and quality controls when returned by the site',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/post/series/8/',detail:{kind:'series',title:'Series'},seasons:[{id:'26',label:'Latest',selected:true}],sources:[
 {kind:'stream',season:'26',episode:'1',quality:'1080p',label:'پخش آنلاین',ref:'play',sampleImage:'https://rooz.example/json/static/img/shots/quality.jpg',subtitlePageUrl:'/subscene/subtitles/series/'},
 {kind:'download',season:'26',episode:'1',quality:'1080p',label:'دانلود مستقیم',ref:'file'},
 {kind:'subtitle',season:'26',episode:'1',quality:'1080p',label:'زیرنویس هماهنگ',ref:'subtitle'}]});
 for(const text of ['پخش آنلاین','دانلود مستقیم','زیرنویس هماهنگ','نمونهٔ کیفیت','سایر زیرنویس‌ها'])assert.ok(app.nodes.content.innerHTML.includes(text));
 app.click({action:'source',source:'1'});assert.equal(app.sent[1].action,'download');assert.equal(app.sent[1].ref,'file');await app.receive(1,{queued:true});
});

test('returning from playback refetches site colours without changing the chosen season',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));app.nodes['source-results']={innerHTML:''};
 const data={url:'/post/series/8/',detail:{kind:'series',title:'Series'},seasons:[{id:'1',label:'First'},{id:'2',label:'Second',selected:true}],sources:[{kind:'stream',ref:'one',label:'قسمت ۰۱',season:'1',episode:'1',color:'#2980b9'}]};
 await app.receive(0,data);app.events.change({target:{dataset:{filter:'season'},value:'1'}});
 app.win.RoozApp.playbackReturned();assert.equal(app.sent[1].url,'/post/series/8/');
 await app.receive(1,{...data,sources:[{...data.sources[0],ref:'fresh',watched:true}]});
 assert.match(app.nodes.content.innerHTML,/value="1" selected/);assert.match(app.nodes.content.innerHTML,/class="primary source-watched"/);
});

test('Back exits explicit field editing before root exit and starts native IME', async () => {
  const app=mounted();await app.receive(0,{url:'/',title:'Home'});
  const input={tagName:'INPUT',matches:()=>true,setAttribute(){},removeAttribute(){},click(){}};
  app.win.document.activeElement=input;
  let prevented=false;app.events.keydown({key:'Enter',preventDefault:()=>{prevented=true;}});
  assert.equal(prevented,true);assert.equal(app.sent[1].action,'keyboard');await app.receive(1,{opened:true});
  assert.equal(app.win.RoozApp.back(),true);assert.equal(app.win.RoozApp.back(),false);
});

test('Downloads is a local view and Back closes its polling lifecycle', async () => {
  const app=mounted();await app.receive(0,{url:'/',title:'Home'});
  app.click({action:'downloads'});assert.equal(app.sent[1].action,'downloads');assert.match(app.nodes.content.innerHTML,/download-results/);
  await app.receive(1,{jobs:[]});assert.equal(app.win.RoozApp.back(),true);assert.match(app.nodes.content.innerHTML,/Home/);assert.equal(app.win.RoozApp.back(),false);
});

async function disposeMounted(app) {
  app.win.RoozApp.back();
  for(let pass=0;pass<4;pass++) {
    app.sent.slice().forEach(request=>app.win.RoozApp.receive({id:request.id,ok:false,error:'test cleanup'}));
    await Promise.resolve();await Promise.resolve();
  }
}

function checkControl(type, group) {
  return {tagName:'INPUT',type,checked:false,disabled:false,dataset:{},clicks:0,
    matches(selector) { if(selector.indexOf(':not')>=0)return false;return selector.indexOf('input')>=0; },
    setAttribute(){},removeAttribute(){},
    click() { this.clicks++;if(type==='radio'){group.forEach(input=>{input.checked=false;});this.checked=true;}else this.checked=!this.checked; }
  };
}

test('remote Enter activates mounted checkbox and respects native radio group selection', async t => {
  const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',forms:[{id:'real-form',fields:[{name:'required',type:'checkbox',required:true},{name:'choice',type:'radio',value:'a'},{name:'choice',type:'radio',value:'b'}]}]});
  const checkbox=checkControl('checkbox',[]),group=[],a=checkControl('radio',group),b=checkControl('radio',group);group.push(a,b);
  function enter(input) { app.win.document.activeElement=input;let prevented=false;app.events.keydown({key:'Enter',preventDefault(){prevented=true;}});assert.equal(prevented,true); }
  enter(checkbox);assert.equal(checkbox.checked,true);enter(checkbox);assert.equal(checkbox.checked,false);
  enter(a);assert.equal(a.checked,true);enter(b);assert.equal(a.checked,false);assert.equal(b.checked,true);enter(b);assert.equal(b.checked,true);
});

for(const localView of ['menu','downloads'])for(const outcome of ['success','error'])for(const timing of ['before Back','after Back']) {
  test('retired mutation reconciles '+localView+' / '+outcome+' / '+timing, async t => {
    const app=mounted();t.after(()=>disposeMounted(app));
    const film={url:'/post/real-film',detail:{id:'real-film',title:'Original',watch:{watch:false}},forms:[]};
    await app.receive(0,film);app.click({action:'toggle',state:'watch',focus:'watch-watch'});
    app.click(localView==='menu'?{action:'menu',menu:'account'}:{action:'downloads'});
    if(localView==='downloads')await app.receive(2,{jobs:[]});
    async function finishMutation() { await app.receive(1,{url:film.url,detail:{id:'real-film',title:'Old mutation DTO',watch:{watch:true}}},outcome==='error'?{ok:false,error:'Mutation denied'}:{}); }
    if(timing==='before Back')await finishMutation();
    assert.equal(app.win.RoozApp.back(),true);
    if(timing==='after Back'){assert.equal(app.sent.filter(request=>request.action==='page').length,1,'wait for native mutation before reconciling');await finishMutation();}
    await Promise.resolve();await Promise.resolve();
    const refetchIndex=app.sent.findIndex((request,index)=>index>0&&request.action==='page');
    assert.ok(refetchIndex>0,'Back must refetch the real affected page');assert.equal(app.sent[refetchIndex].url,film.url);
    await app.receive(refetchIndex,{url:film.url,detail:{id:'real-film',title:'Reconciled real page',watch:{watch:outcome==='success'}}});
    assert.match(app.nodes.content.innerHTML,/Reconciled real page/);assert.doesNotMatch(app.nodes.content.innerHTML,/Old mutation DTO/);
    if(outcome==='error')assert.match(app.nodes.status.innerHTML,/Mutation denied/);
    app.click({action:'toggle',state:'favorite',focus:'watch-favorite'});
    assert.equal(app.sent.filter(request=>request.action==='toggle').length,2,'mutation control must unlock after refetch');
    await app.receive(app.sent.length-1,film);
  });
}

test('long official text has mounted remote scroll mode with a route back to navigation', async t => {
  const app=mounted();t.after(()=>disposeMounted(app));
  await app.receive(0,{url:'/page/terms-of-use/',title:'قوانین',text:Array.from({length:80},(_,i)=>'بند '+i+' متن رسمی بلند برای پیمایش با ریموت.')});
  assert.match(app.nodes.content.innerHTML,/data-scroll-region/);
  const content=app.nodes.content;content.clientHeight=480;content.scrollHeight=5000;app.win.document.activeElement={dataset:{scrollRegion:''},matches(){return false;}};
  let prevented=false;app.events.keydown({key:'ArrowDown',preventDefault(){prevented=true;}});assert.equal(prevented,true);assert.ok(content.scrollTop>0);
  app.win.document.activeElement=content;app.events.keydown({key:'ArrowUp',preventDefault(){}});assert.equal(content.scrollTop,0);
  let navigationFocused=false;const home={dataset:{focus:'route-home'},focus(){navigationFocused=true;}};
  app.win.document.querySelectorAll=()=>[home];app.events.keydown({key:'ArrowRight',preventDefault(){}});assert.equal(navigationFocused,true);
});

test('pending cancellation error survives passive queue polls and later successful polls', async t => {
  t.mock.timers.enable({apis:['setTimeout']});const app=mounted();t.after(()=>disposeMounted(app));
  await app.receive(0,{url:'/',title:'Home'});app.click({action:'downloads'});await app.receive(1,{jobs:[]});
  app.click({action:'cancel-downloads'});assert.equal(app.sent[2].action,'cancelDownloads');
  t.mock.timers.tick(3000);await Promise.resolve();assert.equal(app.sent[3].action,'downloads');
  await app.receive(3,{jobs:[]});await app.receive(2,null,{ok:false,error:'Cancellation denied'});
  assert.match(app.nodes.status.innerHTML,/Cancellation denied/);assert.match(app.nodes.status.innerHTML,/تلاش مجدد/);
  t.mock.timers.tick(3000);await Promise.resolve();await app.receive(4,{jobs:[]});
  assert.match(app.nodes.status.innerHTML,/Cancellation denied/,'passive successful polling must not erase action errors');
});

test('poll errors and status updates do not invalidate pending cancellation or erase its later error', async t => {
  t.mock.timers.enable({apis:['setTimeout']});const app=mounted();t.after(()=>disposeMounted(app));
  await app.receive(0,{url:'/',title:'Home'});app.click({action:'downloads'});await app.receive(1,{jobs:[]});app.click({action:'cancel-downloads'});
  t.mock.timers.tick(3000);await app.receive(3,null,{ok:false,error:'Temporary queue read error'});
  assert.match(app.nodes.status.innerHTML,/Temporary queue read error/);
  await app.receive(2,null,{ok:false,error:'Cancellation failed'});assert.match(app.nodes.status.innerHTML,/Cancellation failed/);
  t.mock.timers.tick(3000);await app.receive(4,null,{ok:false,error:'Another queue read error'});
  assert.match(app.nodes.status.innerHTML,/Cancellation failed/);assert.doesNotMatch(app.nodes.status.innerHTML,/Another queue read error/);
  t.mock.timers.tick(3000);await app.receive(5,{jobs:[]});assert.match(app.nodes.status.innerHTML,/Cancellation failed/);
});

for(const outcome of ['success','error'])test('submit mutation retires safely and uses fresh form refs after '+outcome, async t => {
  const app=mounted();t.after(()=>disposeMounted(app));
  const page={url:'/user/support/',title:'Support',forms:[{id:'old-form-ref',fields:[{name:'content',type:'textarea'}]}]};await app.receive(0,page);
  const form={dataset:{form:'0'},matches:()=>true,querySelector:()=>({value:'Real-shaped user input'}),querySelectorAll:()=>[]};
  function submit(){app.events.submit({target:form,preventDefault(){}});}
  submit();assert.equal(app.sent[1].action,'submit');assert.equal(app.sent[1].formId,'old-form-ref');
  app.click({action:'menu',menu:'account'});app.win.RoozApp.back();
  await app.receive(1,page,outcome==='error'?{ok:false,error:'Submit denied'}:{});
  const index=app.sent.findIndex((request,i)=>i>0&&request.action==='page');assert.ok(index>0);
  await app.receive(index,{url:page.url,title:'Refetched support',forms:[{id:'fresh-form-ref',fields:[{name:'content',type:'textarea'}]}]});
  if(outcome==='error')assert.match(app.nodes.status.innerHTML,/Submit denied/);
  submit();assert.equal(app.sent[app.sent.length-1].action,'submit');assert.equal(app.sent[app.sent.length-1].formId,'fresh-form-ref');await app.receive(app.sent.length-1,page);
});

test('every page can enter remote scrolling without an interactive content tile', async t => {
  const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Long view'});
  const content=app.nodes.content;content.clientHeight=480;content.scrollHeight=5000;
  content.focus=()=>{app.win.document.activeElement=content;};
  app.click({action:'read-page'});assert.equal(app.win.document.activeElement,content);
  app.events.keydown({key:'ArrowDown',preventDefault(){}});assert.ok(content.scrollTop>0);
});

test('watchlist filters use real kind and memberships for all six combinations',()=>{
  const cards=[{id:'1',kind:'film',lists:['watch','favorite']},{id:'2',kind:'series',lists:['watch']},{id:'3',kind:'series',lists:['watched']},{id:'4',kind:'film',lists:['watched']}];
  assert.deepEqual(UI.watchlistCards(cards,'film','watch').map(x=>x.id),['1']);
  assert.deepEqual(UI.watchlistCards(cards,'film','favorite').map(x=>x.id),['1']);
  assert.deepEqual(UI.watchlistCards(cards,'film','watched').map(x=>x.id),['4']);
  assert.deepEqual(UI.watchlistCards(cards,'series','watch').map(x=>x.id),['2']);
  assert.deepEqual(UI.watchlistCards(cards,'series','favorite'),[]);
  assert.deepEqual(UI.watchlistCards(cards,'series','watched').map(x=>x.id),['3']);
});
test('mounted bookmarks switch series and list state without inventing server routes',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/user/watchlist/',watchlist:{available:true},cards:[{id:'1',kind:'film',title:'Only film',url:'/post/film/1/a/',lists:['watch']},{id:'2',kind:'series',title:'Only series',url:'/post/series/2/b/',lists:['watch']},{id:'3',kind:'series',title:'Watched series',url:'/post/series/3/c/',lists:['watched']}]});
 assert.match(app.nodes.content.innerHTML,/Only film/);assert.doesNotMatch(app.nodes.content.innerHTML,/Only series/);
 app.click({action:'watchlist-filter',kind:'series'});assert.match(app.nodes.content.innerHTML,/Only series/);assert.doesNotMatch(app.nodes.content.innerHTML,/Only film/);
 app.click({action:'watchlist-filter',state:'watched'});assert.match(app.nodes.content.innerHTML,/Watched series/);assert.doesNotMatch(app.nodes.content.innerHTML,/Only series/);
 assert.equal(app.sent.length,1,'Filtering is local over real server memberships');
});
test('remote Enter activates the focused card URL once and ignores held repeats',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home'});
 app.win.document.activeElement={tagName:'BUTTON',disabled:false,matches:()=>false,click(){app.click({action:'page',url:'/post/film/42/chosen/'});}};
 let prevented=false;app.events.keydown({key:'Enter',repeat:false,preventDefault(){prevented=true;}});
 assert.equal(prevented,true);assert.equal(app.sent[1].url,'/post/film/42/chosen/');
 app.events.keydown({key:'Enter',repeat:true,preventDefault(){}});assert.equal(app.sent.length,2);
});

test('advanced search from bookmarks follows the selected type and list',()=>{
 const links=[{title:'Search',url:'https://rooz.example/archive/advancedSearch/?watchList=1&type=film'},{title:'Search',url:'https://rooz.example/archive/advancedSearch/?watchList=1&type=series'},{title:'Updates',url:'https://rooz.example/user/watchlist/updates/'}];
 const actual=UI.watchlistLinks(links,'series','favorite');assert.equal(actual.length,2);
 const search=new URL(actual[0].url);assert.equal(search.searchParams.get('type'),'series');assert.equal(search.searchParams.get('favoriteList'),'1');assert.equal(search.searchParams.has('watchList'),false);
 assert.equal(actual[1].title,'Updates');assert.equal(links[1].url.includes('watchList=1'),true,'Original server DTO stays intact');
});

test('home keeps website carousel separate from three ordered shelves',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 const a={id:'1',kind:'film',title:'First slide',url:'/post/film/1/first/',heroImage:'https://rooz.example/banner1.jpg'},b={id:'2',kind:'film',title:'Second slide',url:'/post/film/2/second/',heroImage:'https://rooz.example/banner2.jpg'};
 await app.receive(0,{url:'/',featured:[a,b],sections:[{id:'featured-films',title:'فیلم های برگزیده',cards:[a]},{id:'recent-streams',title:'مشاهدات اخیر پخش آنلاین',cards:[b]},{id:'updated-series',title:'سریال های بروز شده',cards:[]}],cards:[]});
 assert.match(app.nodes.content.innerHTML,/First slide/);assert.match(app.nodes.content.innerHTML,/hero-step/);assert.match(app.nodes.content.innerHTML,/فیلم های برگزیده/);assert.match(app.nodes.content.innerHTML,/مشاهدات اخیر پخش آنلاین/);assert.match(app.nodes.content.innerHTML,/سریال های بروز شده/);
 const hero={innerHTML:''};app.nodes['home-featured']=hero;app.click({action:'hero-step',direction:'1',focus:'hero-next'});assert.match(hero.innerHTML,/Second slide/);assert.match(hero.innerHTML,/\/post\/film\/2\/second\//);
 app.click({action:'hero-step',direction:'1',focus:'hero-next'});assert.match(hero.innerHTML,/First slide/);
 app.click({action:'hero-dot',index:'1',focus:'hero-dot-1'});assert.match(hero.innerHTML,/Second slide/);
});

test('recent streams keep their section poster and original aspect instead of borrowing hero artwork',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 await app.receive(0,{url:'/',sections:[{id:'recent-streams',title:'مشاهدات اخیر پخش آنلاین',cards:[
  {id:'1',kind:'film',title:'Portrait',url:'/post/film/1/',image:'https://images.test/own-poster.jpg',imageAspect:'portrait',heroImage:'https://images.test/hero.jpg'},
  {id:'2',kind:'series',title:'Series',url:'/post/series/2/',image:'https://images.test/series-poster.jpg',imageAspect:'portrait'}
 ]}],cards:[]});
 const html=app.nodes.content.innerHTML;
 assert.match(html,/own-poster\.jpg/);assert.match(html,/series-poster\.jpg/);
 assert.doesNotMatch(html,/hero\.jpg/);assert.doesNotMatch(html,/poster-wrap landscape/);
 assert.match(html,/class="poster-grid"/);
});

test('Home latest list follows feed order with exact targets and live pagination',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 await app.receive(0,{url:'/',featured:[{title:'Hero',url:'/post/film/1/hero/',heroImage:'https://images.test/hero.jpg'}],cards:[
 {id:'2',kind:'film',title:'Second',url:'/post/film/2/second/',catalog:true,catalogOrder:1},
 {id:'3',kind:'film',title:'First',url:'/post/film/3/first/',catalog:true,catalogOrder:0,summary:'Own <synopsis>'}],pagination:[
 {title:'قبلی',disabled:true},{title:'۱',current:true},{title:'۲',url:'/archive/?page=2'},{title:'بعدی',url:'/archive/?page=2'}]});
 const html=app.nodes.content.innerHTML;
 assert.match(html,/class="latest-list"/);assert.match(html,/class="latest-row"/);
 assert.ok(html.indexOf('First')<html.indexOf('Second'));assert.match(html,/Own &lt;synopsis&gt;/);
 assert.match(html,/aria-current="page"/);assert.match(html,/disabled[^>]*>قبلی/);
 assert.match(html,/data-url="\/archive\/\?page=2"/);
 app.click({action:'page',url:'/archive/?page=2'});assert.equal(app.sent[1].url,'/archive/?page=2');
 await app.receive(1,{url:'/archive/?page=2',cards:[{id:'4',kind:'film',title:'Next page real title',url:'/post/film/4/next/',catalog:true}]});
 assert.match(app.nodes.content.innerHTML,/latest-list/);assert.match(app.nodes.content.innerHTML,/Next page real title/);
});
test('carousel renders separate edge arrows, slide count and focusable indicators',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',featured:[
 {title:'One',url:'/post/film/1/one/',heroImage:'https://images.test/one.jpg'},
 {title:'Two',url:'/post/film/2/two/',heroImage:'https://images.test/two.jpg'}]});
 assert.match(app.nodes.content.innerHTML,/hero-arrow hero-prev/);assert.match(app.nodes.content.innerHTML,/hero-arrow hero-next/);
 assert.match(app.nodes.content.innerHTML,/hero-count[^>]*>۱ از ۲/);
 const hero={innerHTML:''};app.nodes['home-featured']=hero;app.click({action:'hero-dot',index:'1',focus:'hero-dot-1'});
 assert.match(hero.innerHTML,/hero-count[^>]*>۲ از ۲/);assert.match(hero.innerHTML,/data-url="\/post\/film\/2\/two\/"/);
});

test('versions use website accordion rows and retain exact native source indices',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 await app.receive(0,{url:'/post/film/1/',detail:{title:'Film'},sources:[
 {kind:'stream',ref:'first-stream',label:'پخش آنلاین',quality:'BluRay 1080p زبان اصلی 2:30:00 3.25 GB Master'},
 {kind:'download',ref:'first-download',label:'دانلود مستقیم',quality:'BluRay 1080p زبان اصلی 2:30:00 3.25 GB Master'},
 {kind:'subtitle',ref:'first-sub',label:'زیرنویس هماهنگ',quality:'BluRay 1080p زبان اصلی 2:30:00 3.25 GB Master'},
 {kind:'stream',ref:'second-stream',label:'پخش آنلاین',quality:'BluRay 720p دو زبانه 2:30:00 1.40 GB Other'}]});
 const html=app.nodes.content.innerHTML;
 assert.doesNotMatch(html,/data-filter="quality"|data-filter="language"/);
 assert.match(html,/source-toggle/);assert.match(html,/aria-expanded="true"/);assert.match(html,/aria-expanded="false"/);
 assert.match(html,/version-actions/);assert.match(html,/دانلود مستقیم/);assert.match(html,/زیرنویس هماهنگ/);assert.match(html,/3.25 GB/);
 assert.doesNotMatch(html,/class="source-row"/);
 app.nodes['source-results']={innerHTML:''};app.click({action:'source-toggle',group:'0',expanded:'true',focus:'source-group-0'});
 assert.match(app.nodes['source-results'].innerHTML,/id="version-body-0" hidden/);
 app.click({action:'source-toggle',group:'3',expanded:'false',focus:'source-group-3'});
 assert.match(app.nodes['source-results'].innerHTML,/id="version-body-3">/);
 assert.equal(app.sent.length,1,'expanding is local');
 app.click({action:'source',source:'3'});assert.equal(app.sent[1].ref,'second-stream');assert.equal(app.sent[1].action,'play');await app.receive(1,{opened:true});
});

test('release extras show quality image locally and navigate subtitle directory as a page',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/post/film/1/',detail:{title:'Film'},sources:[{kind:'download',ref:'real-download',label:'دانلود مستقیم',quality:'1080p',sampleImage:'https://rooz.example/json/static/img/shots/a.jpg',subtitlePageUrl:'/subscene/subtitles/film/'}]});
 assert.match(app.nodes.content.innerHTML,/نمونهٔ کیفیت/);assert.match(app.nodes.content.innerHTML,/سایر زیرنویس‌ها/);
 assert.match(app.nodes.content.innerHTML,/data-action="page" data-url="\/subscene\/subtitles\/film\/"/);
 app.nodes['source-results']={innerHTML:''};app.click({action:'source-sample',group:'0',focus:'sample-0'});
 assert.match(app.nodes['source-results'].innerHTML,/class="version-sample"/);assert.match(app.nodes['source-results'].innerHTML,/a.jpg/);
 assert.equal(app.sent.length,1,'sample view must not start a download');
});

test('account chrome follows confirmed session, retained unknown page and expiry',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home',authState:'authenticated'});
 assert.match(app.nodes['session-actions'].innerHTML,/حساب کاربری/);assert.doesNotMatch(app.nodes['session-actions'].innerHTML,/ورود به حساب/);
 app.click({action:'menu',menu:'account'});assert.doesNotMatch(app.nodes.content.innerHTML,/data-action="login"/);assert.match(app.nodes.content.innerHTML,/data-action="logout"/);
 app.click({action:'page',url:'/other/'});await app.receive(1,{url:'/other/',authState:'unknown'});assert.doesNotMatch(app.nodes['session-actions'].innerHTML,/ورود به حساب/);
 app.click({action:'page',url:'/user/panel/'});await app.receive(2,null,{ok:false,error:'Login required',authRequired:true});
 assert.match(app.nodes['session-actions'].innerHTML,/ورود به حساب/);assert.doesNotMatch(app.nodes['session-actions'].innerHTML,/data-action="logout"/);
});
test('logout and auth-return recheck session without claiming successful login from callback alone',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',authState:'authenticated'});
 app.click({action:'logout'});await app.receive(1,{});assert.match(app.nodes['session-actions'].innerHTML,/ورود به حساب/);
 await app.receive(2,{url:'/',authState:'guest'});app.win.RoozApp.authChanged();
 assert.doesNotMatch(app.nodes['session-actions'].innerHTML,/data-action="logout"/);
 await app.receive(3,{url:'/',authState:'authenticated'});assert.match(app.nodes['session-actions'].innerHTML,/حساب کاربری/);
});

test('latest row opens its own detail and exposes three independent list actions',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 const home={url:'/',cards:[{id:'42',kind:'film',title:'Own movie',url:'/post/film/42/own/',catalog:true,lists:['favorite']}]};
 await app.receive(0,home);
 const html=app.nodes.content.innerHTML;
 assert.equal((html.match(/data-action="card-toggle"/g)||[]).length,3);
 assert.match(html,/data-state="favorite"[^>]*aria-pressed="true"[^>]*class="selected"/);
 assert.match(html,/data-state="watch"[^>]*aria-pressed="false"[^>]*class=""/);
 assert.match(html,/data-state="watched"[^>]*aria-pressed="false"[^>]*class=""/);
 assert.doesNotMatch(html,/>جزئیات</);
 assert.match(html,/data-action="page"[^>]*data-url="\/post\/film\/42\/own\/"[^>]*class="latest-open"/);
 for(const state of ['watch','favorite','watched']){
  const count=app.sent.length;
  app.click({action:'card-toggle',itemId:'42',state,focus:'latest-film-42-'+state});
  assert.equal(app.sent.length,count+1);
  assert.equal(app.sent[count].action,'toggle');assert.equal(app.sent[count].itemId,'42');assert.equal(app.sent[count].state,state);
  await app.receive(count,home);
 }
 app.click({action:'page',url:'/post/film/42/own/'});
 assert.equal(app.sent.at(-1).url,'/post/film/42/own/');
});

test('latest votes preserve actual labels and send own post id without opening detail',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 await app.receive(0,{url:'/',cards:[{id:'42',kind:'film',title:'Own',url:'/post/film/42/',catalog:true,metadata:['۱۶۴ دقیقه','امتیاز منتقدین: 95 / 100','ستارگان: Actor One'],votes:[{id:'42',action:'plike',label:'٪۷۳'},{id:'42',action:'pdislike',label:'٪۲۷'}]}]});
 assert.match(app.nodes.content.innerHTML,/٪۷۳/);assert.match(app.nodes.content.innerHTML,/thumbs-down/);assert.match(app.nodes.content.innerHTML,/data-lucide="users-round"/);
 app.click({action:'card-vote',itemId:'42',vote:'pdislike',focus:'latest-film-42-pdislike'});
 assert.equal(app.sent.length,2);assert.equal(app.sent[1].action,'vote');assert.equal(app.sent[1].itemId,'42');assert.equal(app.sent[1].vote,'pdislike');
});

test('latest titles show complete real metadata and consistent shelf more targets',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',sections:[{id:'featured-films',title:'فیلم‌های برگزیده',moreUrl:'/archive/featured/',cards:[{id:'1',kind:'film',title:'Featured',url:'/post/film/1/'}]}],cards:[{id:'8',kind:'film',title:'Eight',url:'/post/film/8/',catalog:true,metadata:['۱۰۵ دقیقه','امتیاز ۸','کشور Example','کارگردان Director','ستارگان Actor One'],summary:'Complete own story'}]});
 const html=app.nodes.content.innerHTML;for(const info of ['۱۰۵ دقیقه','امتیاز ۸','کارگردان Director','ستارگان Actor One','Complete own story'])assert.ok(html.includes(info));
 assert.match(html,/shelf-more/);assert.match(html,/data-url="\/archive\/featured\/"/);assert.match(html,/chevron-left/);
 assert.doesNotMatch(html,/<header class="home-header/);
});

test('expired session cannot be revived by locally rerendering cached authenticated page',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home',authState:'authenticated'});
 app.click({action:'page',url:'/user/panel/'});await app.receive(1,null,{ok:false,error:'Expired',authRequired:true});
 assert.match(app.nodes['session-actions'].innerHTML,/ورود به حساب/);
 app.click({action:'menu',menu:'account'});app.win.RoozApp.back();
 assert.match(app.nodes['session-actions'].innerHTML,/ورود به حساب/);
});

test('successful logout reconciles account even after navigating away while it was pending',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',authState:'authenticated'});
 app.click({action:'logout'});assert.equal(app.sent[1].action,'logout');
 app.click({action:'page',url:'/archive/series/'});
 // Page could have been fetched before native logout cleared the cookie jar.
 await app.receive(2,{url:'/archive/series/',authState:'authenticated'});
 await app.receive(1,{});
 assert.match(app.nodes['session-actions'].innerHTML,/ورود به حساب/);
 const refetch=app.sent[app.sent.length-1];assert.equal(refetch.action,'page');assert.equal(refetch.url,'/');
 await app.receive(app.sent.length-1,{url:'/',authState:'guest'});
});

test('remote navigation keeps horizontal movement in its row and vertical movement in its column',()=>{
 assert.equal(typeof UI.directionalTarget,'function');
 const active={id:'middle',left:100,top:100,width:80,height:120};
 const items=[{id:'next',left:200,top:100,width:80,height:120},{id:'diagonal',left:150,top:260,width:80,height:120},{id:'below',left:100,top:300,width:80,height:120}];
 assert.equal(UI.directionalTarget(active,items,'ArrowRight').id,'next');
 assert.equal(UI.directionalTarget(active,items,'ArrowDown').id,'below');
 assert.equal(UI.directionalTarget(active,items.filter(x=>x.id!=='next'),'ArrowRight'),null,'edge must not jump diagonally into another shelf');
});
test('virtual cursor toggle is exposed and label reflects actual native input mode',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));app.nodes['input-mode']={innerHTML:'',setAttribute(name,value){this[name]=value;}};
 await app.receive(0,{url:'/',title:'Home'});
 app.click({action:'input-mode'});assert.equal(app.sent[1].action,'inputMode');await app.receive(1,{cursor:true});
 assert.match(app.nodes['input-mode'].innerHTML,/نشانگر روشن/);assert.equal(app.nodes['input-mode']['aria-pressed'],'true');
 app.win.RoozApp.inputChanged({cursor:false});assert.match(app.nodes['input-mode'].innerHTML,/نشانگر مجازی/);
});

test('virtual cursor can scroll back up while its top edge is over the fixed header',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Scrollable page'});
 const content=app.nodes.content;content.clientHeight=500;content.scrollHeight=3000;content.scrollTop=700;
 const header={closest:()=>null};content.contains=target=>target===content;
 assert.equal(typeof app.events.wheel,'function','A wheel over the fixed header must reach the content pane');
 let prevented=false;const event={target:header,deltaY:-120,deltaMode:0,preventDefault(){prevented=true;}};
 app.events.wheel(event);assert.equal(content.scrollTop,700,'Physical mouse behavior remains browser owned');
 app.win.RoozApp.inputChanged({cursor:true});app.events.wheel(event);assert.equal(content.scrollTop,580);assert.equal(prevented,true);
 content.scrollTop=40;app.events.wheel(event);assert.equal(content.scrollTop,0,'Upward pan stops at the page start');
 content.scrollTop=700;prevented=false;app.events.wheel({...event,target:content});assert.equal(content.scrollTop,700,'Content wheels remain native to avoid double scrolling');assert.equal(prevented,false);
 app.events.wheel({...event,target:{closest:()=>({})}});assert.equal(content.scrollTop,700,'Nested navigation scrolling keeps its own target');
 app.win.RoozApp.inputChanged({cursor:false});app.events.wheel(event);assert.equal(content.scrollTop,700);
});

test('login return refreshes the original page and keeps scroll without claiming success on open',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));const film={url:'/post/film/42/own/',title:'Own film',authState:'guest',detail:{title:'Own film',id:'42',watch:{watch:false}}};await app.receive(0,film);app.nodes.content.scrollTop=380;
 app.click({action:'login'});await app.receive(1,{opened:true});assert.doesNotMatch(app.nodes.status.innerHTML,/صفحهٔ ورود باز شد/);
 assert.equal(typeof app.win.RoozApp.authFinished,'function');app.win.RoozApp.authFinished({authenticated:true});
 assert.equal(app.sent[2].url,film.url);await app.receive(2,{...film,authState:'authenticated'});
 assert.equal(app.nodes.content.scrollTop,380);assert.match(app.nodes['session-actions'].innerHTML,/خروج از حساب/);
 const count=app.sent.length;app.win.RoozApp.authFinished({authenticated:true});assert.equal(app.sent.length,count,'Duplicate callback never launches a second refresh');
});
test('cancelled login keeps the same page and session state',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Original page',authState:'guest'});app.nodes.content.scrollTop=220;
 app.click({action:'login'});await app.receive(1,{opened:true});assert.equal(typeof app.win.RoozApp.authFinished,'function');
 app.win.RoozApp.authFinished({authenticated:false});assert.equal(app.sent.length,2);assert.equal(app.nodes.content.scrollTop,220);assert.match(app.nodes.content.innerHTML,/Original page/);assert.match(app.nodes.status.innerHTML,/ورود لغو شد/);
});
test('login completes the originally requested protected route instead of returning to home',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home',authState:'guest'});
 app.click({action:'page',url:'/user/watchlist/'});await app.receive(1,null,{ok:false,error:'Login required',authRequired:true});
 app.click({action:'login'});await app.receive(2,{opened:true});app.win.RoozApp.authFinished({authenticated:true});
 assert.equal(app.sent[3].url,'/user/watchlist/');await app.receive(3,{url:'/user/watchlist/',title:'My lists',authState:'authenticated'});
});
test('login returns to the account menu with refreshed session actions',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home',authState:'guest'});
 app.click({action:'menu',menu:'account'});app.click({action:'login'});await app.receive(1,{opened:true});
 const returned=app.win.RoozApp.authFinished({authenticated:true});await app.receive(2,{url:'/',title:'Home',authState:'authenticated'});await returned;
 assert.match(app.nodes.content.innerHTML,/حساب و اشتراک/);assert.match(app.nodes.content.innerHTML,/خروج از حساب/);
});
test('failure to open login unlocks the action for another attempt',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home'});
 app.click({action:'login'});await app.receive(1,null,{ok:false,error:'Cannot open login'});
 app.click({action:'login'});assert.equal(app.sent[2].action,'login');await app.receive(2,{opened:true});app.win.RoozApp.authFinished({authenticated:false});
});
test('official text pages do not display remote instruction hints',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/page/terms-of-use/',title:'Terms',text:['Actual official content']});
 assert.match(app.nodes.content.innerHTML,/Actual official content/);assert.doesNotMatch(app.nodes.content.innerHTML,/class="reading-hint"/);
});

test('advanced search puts site filters above results and resubmits their exact values',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 const url='/archive/advancedSearch/';
 const names=['genre','genre2','country','language','type','imdb','subtitle','dubbed','quality','order','from','to'];
 const choices=['all','8','35','all','series','75','true','both','BluRay 1080p','rating','2022','2026'];
 const fields=names.map((name,index)=>index>=10?{type:'text',name,label:name,value:index===10?'2020':'2026'}:{
  type:'select',name,label:name==='genre2'?'ژانر ۲':name,
  options:[{value:choices[index],label:'گزینه',selected:true}]
 });
 const form={id:'server-form',advancedSearch:true,fields};
 await app.receive(0,{url,title:'جستجوی پیشرفته',forms:[form],cards:[{id:'9',title:'Example result',url:'/post/film/9/',catalog:true}]});
 const html=app.nodes.content.innerHTML;
 assert.ok(html.indexOf('ژانر ۲')<html.indexOf('Example result'));assert.match(html,/value="8" selected/);
 const target={dataset:{form:'0'},matches:()=>true,querySelector:s=>({value:choices[Number(s.match(/\d+/)[0])]}),querySelectorAll:()=>[]};
 app.events.submit({target,preventDefault(){}});
 assert.deepEqual(app.sent[1].values,Object.fromEntries(names.map((name,index)=>[name,choices[index]])));
 assert.equal(app.sent[1].action,'submit');
 await app.receive(1,{url:url+'?genre2=8&from=2022',title:'جستجوی پیشرفته',forms:[form]});
 assert.match(app.nodes.content.innerHTML,/نتیجه‌ای پیدا نشد/);
 assert.equal(app.win.RoozApp.back(),true);
 assert.equal(app.sent[2].url,url);await app.receive(2,{url,title:'جستجوی پیشرفته',forms:[form]});
});

test('theme loads with the saved appearance and switches only on the native preference response',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 await app.receive(0,{url:'/',title:'Home'});
 const root={theme:'light',setAttribute(_,value){this.theme=value;}};
 const button={innerHTML:'',setAttribute(name,value){this[name]=value;}};
 app.win.document.documentElement=root;app.nodes['theme-mode']=button;
 app.click({action:'theme'});
 assert.equal(app.sent[1].action,'theme');assert.equal(root.theme,'light');
 await app.receive(1,{light:false});assert.equal(root.theme,'dark');assert.match(button.innerHTML,/تم روشن/);
 app.click({action:'theme'});await app.receive(2,{light:true});assert.equal(root.theme,'light');
 assert.equal(button['aria-pressed'],'true');assert.match(button.innerHTML,/تم تیره/);
});

test('film and series destinations retain their catalog mode even on shared search endpoint', async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 await app.receive(0,{url:'/',title:'Home'});
 const forms=[{id:'filter',advancedSearch:true,fields:[]}];
 const cards=[{id:'1',kind:'film',title:'Complete Film (2026)',url:'/post/film/1/',catalog:true},{id:'2',kind:'series',title:'Complete Series (2025)',url:'/post/series/2/'}];
 app.click({action:'page',url:'/archive/category/new-films/'});
 await app.receive(1,{url:'/archive/advancedSearch/?type=film',forms,cards,pagination:[{url:'/archive/advancedSearch/2/?type=film',title:'2'}]});
 assert.match(app.nodes.content.innerHTML,/Complete Film/);assert.doesNotMatch(app.nodes.content.innerHTML,/Complete Series|advanced-form|نتایج جستجو/);
 app.click({action:'page',url:'/archive/advancedSearch/2/?type=film',focus:'pagination-0'});
 await app.receive(2,{url:'/archive/advancedSearch/2/?type=film',forms,cards});
 assert.doesNotMatch(app.nodes.content.innerHTML,/advanced-form|Complete Series/);
 app.click({action:'page',url:'/archive/series/'});
 await app.receive(3,{url:'/archive/advancedSearch/?type=series',forms,cards});
 assert.match(app.nodes.content.innerHTML,/Complete Series/);assert.doesNotMatch(app.nodes.content.innerHTML,/advanced-form|Complete Film/);
 app.click({action:'route',route:'advanced'});
 await app.receive(4,{url:'/archive/advancedSearch/',forms,cards});
 assert.match(app.nodes.content.innerHTML,/advanced-form/);assert.match(app.nodes.content.innerHTML,/Complete Series/);assert.match(app.nodes.content.innerHTML,/Complete Film/);
});

test('cinema browse defaults to full-title poster grid and retains rich list mode',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/',title:'Home'});
 app.click({action:'page',url:'/archive/category/new-films/'});
 const cards=[{kind:'film',id:'8',title:'The Complete Film Title (2026)',url:'/post/film/8/',catalog:true,summary:'Full synopsis for list',metadata:['Director: Example']}];
 await app.receive(1,{url:'/archive/category/new-films/',cards});
 assert.match(app.nodes.content.innerHTML,/poster-grid/);assert.match(app.nodes.content.innerHTML,/The Complete Film Title/);
 assert.doesNotMatch(app.nodes.content.innerHTML,/latest-row/);
 app.click({action:'catalog-layout',layout:'list',focus:'layout-list'});
 assert.match(app.nodes.content.innerHTML,/latest-row/);assert.match(app.nodes.content.innerHTML,/Full synopsis for list/);
 assert.match(app.nodes.content.innerHTML,/Director: Example/);assert.equal(app.sent.length,2);
 app.click({action:'catalog-layout',layout:'grid',focus:'layout-grid'});
 assert.match(app.nodes.content.innerHTML,/poster-grid/);assert.equal(app.sent.length,2);
});
test('home prioritizes real recent streams and search stays accessible from rail',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));
 const card={kind:'film',title:'Actual title',url:'/post/film/8/',image:'https://images.test/poster.jpg'};
 await app.receive(0,{url:'/',featured:[{...card,heroImage:'https://images.test/hero.jpg'}],sections:[
  {id:'featured-films',title:'Featured',cards:[card]},{id:'recent-streams',title:'Recent',cards:[card]}]});
 assert.ok(app.nodes.content.innerHTML.indexOf('data-section="recent-streams"')<app.nodes.content.innerHTML.indexOf('data-section="featured-films"'));
 assert.match(app.nodes.content.innerHTML,/جزئیات و پخش/);
 assert.match(app.nodes['primary-nav'].innerHTML,/data-menu="explore"[^>]*>.*جستجو/);
 app.click({action:'menu',menu:'explore'});assert.match(app.nodes.content.innerHTML,/route-advanced/);
});

test('rail groups primary destinations and moves tools to settings',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/'});
 const rail=app.nodes['primary-nav'].innerHTML;
 assert.equal((rail.match(/<button /g)||[]).length,6);
 assert.doesNotMatch(rail,/menu-account|data-action="downloads"/);
 assert.match(app.nodes['settings-nav'].innerHTML,/data-menu="settings"/);
 app.click({action:'menu',menu:'settings',focus:'menu-settings'});
 assert.match(app.nodes.content.innerHTML,/data-action="downloads"/);
 assert.match(app.nodes.content.innerHTML,/data-action="input-mode"/);
 assert.match(app.nodes.content.innerHTML,/data-action="theme"/);
 app.click({action:'menu',menu:'account',focus:'menu-account'});
 assert.equal(app.win.RoozApp.back(),true);
 assert.match(app.nodes.content.innerHTML,/<h1>تنظیمات<\/h1>/);
});

test('TV rail stays expanded when focus moves between its buttons',async t=>{
 const app=mounted();t.after(()=>disposeMounted(app));await app.receive(0,{url:'/'});
 const rail=app.nodes['tv-rail'];
 const first={dataset:{focus:'route-home'},closest:()=>rail};
 const second={dataset:{focus:'route-films'},closest:()=>rail};
 const content={dataset:{focus:'film'},closest:()=>null};
 rail.contains=target=>target===first||target===second;
 app.events.focusin({target:first});
 assert.equal(rail.classList.contains('is-expanded'),true);
 app.events.focusout({target:first,relatedTarget:second});
 assert.equal(rail.classList.contains('is-expanded'),true);
 app.events.focusout({target:second,relatedTarget:content});
 assert.equal(rail.classList.contains('is-expanded'),false);
});

test('browse shelves use official URLs and ignore off-site categories',()=>{
  const shelves=UI.browseShelves('artists',[
    {title:'۱۰۰ بازیگر برتر مرد',url:'/archive/playlist/show/actors/'},
    {title:'۵۰ بازیگر برتر زن',url:'https://outside.example/archive/playlist/show/actresses/'},
    {title:'50 بازیگر برتر زن',url:'/archive/playlist/show/actresses/'}
  ]);
  assert.deepEqual(shelves.map(s=>s.id),['artists-directors','artists-actors','artists-actresses']);
  assert.equal(shelves[1].url,'/archive/playlist/show/actors/');
  assert.equal(shelves[2].url,'/archive/playlist/show/actresses/');
});

test('TV catalog opens a shelf collection, uses its pagination, and Back returns to the hub',async t=>{
  const app=mounted();t.after(()=>disposeMounted(app));
  await app.receive(0,{title:'Home',url:'/',browseLinks:[{title:'سریال های جدید',url:'/archive/new-series/'}]});
  app.click({action:'route',route:'series'});
  await Promise.resolve();await Promise.resolve();
  assert.match(app.nodes.content.innerHTML,/data-shelf-rail="series-new"/);
  assert.match(app.nodes.content.innerHTML,/نمایش همه/);
  app.click({action:'collection',collection:'series-new',focus:'all-series-new'});
  assert.equal(app.sent[1].url,'/archive/new-series/');
  await app.receive(1,{url:'/archive/new-series/',cards:[{kind:'series',id:'8',url:'/post/series/8/',title:'Series One',summary:'Series synopsis',metadata:['ژانر: درام'],image:'https://images.test/series.jpg'}],pagination:[{title:'2',url:'/archive/new-series/2/'}]});
  assert.match(app.nodes.content.innerHTML,/Series One/);
  assert.match(app.nodes.content.innerHTML,/latest-row/);
  assert.match(app.nodes.content.innerHTML,/Series synopsis/);
  assert.match(app.nodes.content.innerHTML,/ژانر: درام/);
  assert.doesNotMatch(app.nodes.content.innerHTML,/poster-grid|poster-card|catalog-display/);
  app.click({action:'page',url:'/archive/new-series/2/',focus:'pagination-0'});
  await app.receive(2,{url:'/archive/new-series/2/',cards:[{kind:'series',id:'9',url:'/post/series/9/',title:'Series Two'}]});
  assert.match(app.nodes.content.innerHTML,/Series Two/);
  assert.match(app.nodes.content.innerHTML,/latest-row/);
  assert.doesNotMatch(app.nodes.content.innerHTML,/poster-grid|poster-card/);
  assert.equal(app.win.RoozApp.back(),true);
  await Promise.resolve();await Promise.resolve();
  assert.equal(app.sent.length,3,'Back does not reload earlier collection pages');
  assert.match(app.nodes.content.innerHTML,/data-shelf-rail="series-new"/);
});

test('browse labels handle direction marks and valid film-category routes',()=>{
  const shelves=UI.browseShelves('films',[
    {title:'\u200fفیلم های سه بعدی',url:'/category/three-d/'},
    {title:'\u200fباکس آفیس',url:'/box-office/'},
    {title:'فیلم های جدید',url:'https://outside.example/category/wrong/'}
  ]);
  assert.equal(shelves.find(s=>s.id==='films-three-d').url,'/category/three-d/');
  assert.equal(shelves.find(s=>s.id==='films-box-office').url,'/box-office/');
  assert.equal(shelves.find(s=>s.id==='films-new').url,'/archive/category/new-films/');
});
test('directory View All shows the image paired with the right channel',async t=>{
  const app=mounted();t.after(()=>disposeMounted(app));
  await app.receive(0,{title:'Home',url:'/',browseLinks:[{title:'لیست کانال ها',url:'/page/channels/'}]});
  app.click({action:'route',route:'series'});
  await Promise.resolve();await Promise.resolve();
  app.click({action:'collection',collection:'series-channels',focus:'all-series-channels'});
  assert.equal(app.sent[1].url,'/page/channels/');
  await app.receive(1,{url:'/page/channels/',links:[{title:'Example Channel',kind:'page',url:'/archive/channels/example/',image:'https://jack.steve-mcqueen.com/img/example.png'}]});
  assert.match(app.nodes.content.innerHTML,/collection-directory/);
  assert.match(app.nodes.content.innerHTML,/directory-row/);
  assert.doesNotMatch(app.nodes.content.innerHTML,/poster-grid|poster-card/);
  assert.match(app.nodes.content.innerHTML,/example\.png/);
  assert.match(app.nodes.content.innerHTML,/Example Channel/);
});


test('film View All uses rich home rows for every title and returns from detail to the same collection',async t=>{
  const app=mounted();t.after(()=>disposeMounted(app));
  await app.receive(0,{title:'Home',url:'/',browseLinks:[{title:'فیلم های جدید',url:'/archive/category/new-films/'}]});
  app.click({action:'route',route:'films'});await Promise.resolve();await Promise.resolve();
  assert.match(app.nodes.content.innerHTML,/data-shelf-rail="films-new"/);
  app.click({action:'collection',collection:'films-new',focus:'all-films-new'});
  assert.match(app.nodes.content.innerHTML,/sk-latest-row/);
  const films={url:'/archive/category/new-films/',cards:[
    {kind:'film',id:'8',url:'/post/film/8/',title:'Film One',summary:'Site <synopsis>',metadata:['کشور: ایران','کارگردان: Example'],image:'https://images.test/film.jpg'},
    {kind:'film',id:'9',url:'/post/film/9/',title:'Film Two',catalog:true,lists:['favorite']}],
    sections:[{id:'extra',title:'Extra',cards:[{kind:'film',id:'9',url:'/post/film/9/',title:'Film Two'}]}]};
  await app.receive(1,films);
  const html=app.nodes.content.innerHTML;
  assert.equal((html.match(/class="latest-row"/g)||[]).length,2);
  assert.match(html,/Site &lt;synopsis&gt;/);
  assert.match(html,/کارگردان: Example/);
  assert.match(html,/film.jpg/);
  assert.match(html,/data-focus="latest-film-9-favorite" aria-label="مورد علاقه" aria-pressed="true"/);
  assert.doesNotMatch(html,/poster-grid|poster-card|catalog-display/);
  app.click({action:'page',url:'/post/film/8/',focus:'latest-film-8'});
  await app.receive(2,{url:'/post/film/8/',detail:{kind:'film',title:'Film One'}});
  assert.equal(app.win.RoozApp.back(),true);
  assert.equal(app.sent[3].url,films.url);
  await app.receive(3,films);
  assert.match(app.nodes.content.innerHTML,/collection-media/);
  assert.equal(app.win.RoozApp.back(),true);
  assert.match(app.nodes.content.innerHTML,/data-shelf-rail="films-new"/);
});

test('artists View All uses portrait and name rows and not film controls, including next page',async t=>{
  const app=mounted();t.after(()=>disposeMounted(app));
  await app.receive(0,{title:'Home',url:'/',browseLinks:[{title:'۱۰۰ بازیگر برتر مرد',url:'/archive/playlist/show/actors/'}]});
  app.click({action:'route',route:'artists'});await Promise.resolve();await Promise.resolve();
  assert.match(app.nodes.content.innerHTML,/data-shelf-rail="artists-actors"/);
  app.click({action:'collection',collection:'artists-actors',focus:'all-artists-actors'});
  await app.receive(1,{url:'/archive/playlist/show/actors/',cards:[
    {kind:'person',id:'1',title:'Actor <One>',url:'/person/1/',image:'https://images.test/actor.jpg',subtitle:'Actor'},
    {kind:'person',id:'2',title:'Actor Two',url:'/person/2/'},
    {kind:'film',id:'3',title:'Unrelated film',url:'/post/film/3/'}],
    pagination:[{title:'2',url:'/archive/playlist/show/actors/2/'}]});
  const html=app.nodes.content.innerHTML;
  assert.match(html,/collection-people/);
  assert.equal((html.match(/class="directory-row"/g)||[]).length,2);
  assert.match(html,/Actor &lt;One&gt;/);assert.match(html,/actor.jpg/);
  assert.doesNotMatch(html,/poster-grid|poster-card|card-toggle|Unrelated film/);
  app.click({action:'page',url:'/archive/playlist/show/actors/2/',focus:'pagination-0'});
  await app.receive(2,{url:'/archive/playlist/show/actors/2/',cards:[{kind:'person',title:'Actor Three',url:'/person/3/'}]});
  assert.match(app.nodes.content.innerHTML,/collection-people/);
  assert.match(app.nodes.content.innerHTML,/Actor Three/);
  assert.equal(app.win.RoozApp.back(),true);
  assert.match(app.nodes.content.innerHTML,/data-shelf-rail="artists-actors"/);
});
