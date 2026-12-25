(function (root, factory) {
  'use strict';
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  if (root && root.document) api.mount(root);
})(typeof window !== 'undefined' ? window : null, function () {
  'use strict';
  const list = value => Array.isArray(value) ? value : [];
  const str = value => value == null ? '' : String(value);
  function escapeHtml(value) {
    return str(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  }
  function httpsUrl(value) {
    const raw = str(value);
    if (!/^https:\/\//i.test(raw) || /[\u0000-\u0020\u007f\\]/.test(raw)) return '';
    try { const url = new URL(raw); return url.protocol === 'https:' && !url.username && !url.password ? raw : ''; } catch (_) { return ''; }
  }
  function safePageUrl(value) {
    const raw = str(value);
    return /^\/(?!\/)/.test(raw) && !/[\u0000-\u0020\u007f\\]/.test(raw) ? raw : httpsUrl(raw);
  }
  function imageUrl(value) { const url = httpsUrl(value); return url ? '/image?url=' + encodeURIComponent(url) : ''; }
  function safeSourceColor(value){
    const colour=str(value).trim().toLowerCase();if(/^#[a-f0-9]{6}$/.test(colour))return colour;
    const rgb=colour.match(/^rgb\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)$/);
    return rgb&&rgb.slice(1).every(n=>Number(n)<=255)?'rgb('+rgb.slice(1).map(Number).join(',')+')':'';
  }
  function sourceWatched(source){return source.watched===true;}
  function watchlistCards(cards,kind,state){return list(cards).filter(card=>card.kind===kind&&list(card.lists).includes(state));}
  function watchlistLinks(links,kind,state){
    return list(links).map(link=>{
      try{const target=new URL(link.url);
        if(target.pathname==='/archive/advancedSearch/'&&['watchList','favoriteList','watchedList'].some(key=>target.searchParams.has(key))){
          if(target.searchParams.get('type')!==kind)return null;
          ['watchList','favoriteList','watchedList'].forEach(key=>target.searchParams.delete(key));target.searchParams.set(state+'List','1');
          return Object.assign({},link,{url:target.href});
        }
      }catch(_){}return link;
    }).filter(Boolean);
  }
  function sourceAction(source) {
    if (!source || !source.ref) return null;
    return source.kind === 'stream' ? 'play' : ['download','subtitle','audio'].includes(source.kind) ? 'download' : null;
  }
  function serializeFields(fields, controls, files, submitIndex) {
    const values = Object.create(null);
    list(fields).forEach((field, index) => {
      const name = str(field.name), type = str(field.type).toLowerCase(), control = controls[index];
      if (!name || type === 'hidden' || type === 'button' || type === 'reset') return;
      if (type === 'submit') { if (index === submitIndex) values[name] = str(field.value); return; }
      if (type === 'file') { if (files[name] && files[name].fileRef) values[name] = str(files[name].fileRef); return; }
      if (!control || ((type === 'checkbox' || type === 'radio') && !control.checked)) return;
      values[name] = str(control.value);
    });
    return values;
  }
  function createClient(send, options) {
    options = options || {};
    let sequence = 0;
    const pending = new Map(), timeout = options.timeout || 720000;
    function request(action, payload) {
      return new Promise((resolve, reject) => {
        const id = 'tv-' + Date.now().toString(36) + '-' + (++sequence);
        const timer = setTimeout(() => {
          pending.delete(id); reject(new Error('زمان دریافت پاسخ به پایان رسید. دوباره تلاش کنید.'));
        }, timeout);
        pending.set(id, {resolve,reject,timer});
        try { send(JSON.stringify(Object.assign({}, payload, {id,action}))); }
        catch (_) { clearTimeout(timer); pending.delete(id); reject(new Error('ارتباط با برنامه برقرار نشد. دوباره تلاش کنید.')); }
      });
    }
    function receive(response) {
      if (!response || typeof response !== 'object' || !pending.has(response.id)) return false;
      const item = pending.get(response.id); pending.delete(response.id); clearTimeout(item.timer);
      if (response.ok === true) item.resolve(response.data);
      else {
        const error = new Error(str(response.error) || 'دریافت اطلاعات انجام نشد.');
        error.authRequired = response.authRequired === true;
        error.externalUrl = httpsUrl(response.externalUrl);
        item.reject(error);
      }
      return true;
    }
    return {request,receive};
  }
  function chosenSubmitter(event, fallback) { return event.submitter || fallback || null; }
  function createViewPoller(read, onData, onError, options) {
    options = options || {};
    const schedule = options.schedule || setTimeout, cancel = options.cancel || clearTimeout;
    let generation = 0, active = false, timer = null;
    async function poll(token) {
      try { const data = await read(); if (active && token === generation) onData(data); }
      catch (error) { if (active && token === generation) onError(error); }
      if (active && token === generation) timer = schedule(() => poll(token), options.interval || 3000);
    }
    return {
      start: function () { active = true; if (timer != null) cancel(timer); poll(++generation); },
      stop: function () { active = false; ++generation; if (timer != null) cancel(timer); timer = null; }
    };
  }
  function createNavigation() {
    let generation = 0; const history = [];
    return {begin: () => ++generation, current: token => generation === token, push: entry => history.push(entry), back: () => history.pop() || null, depth: () => history.length};
  }
  function directionalTarget(active,targets,key){
    if(!active||!['ArrowUp','ArrowDown','ArrowLeft','ArrowRight'].includes(key))return null;
    const horizontal=key==='ArrowLeft'||key==='ArrowRight',positive=key==='ArrowRight'||key==='ArrowDown';
    const ax=active.left+active.width/2,ay=active.top+active.height/2;
    const candidates=list(targets).filter(t=>t!==active).map(target=>{
      const dx=target.left+target.width/2-ax,dy=target.top+target.height/2-ay,primary=horizontal?dx:dy;
      const overlap=horizontal?Math.min(active.top+active.height,target.top+target.height)-Math.max(active.top,target.top):Math.min(active.left+active.width,target.left+target.width)-Math.max(active.left,target.left);
      const aligned=overlap>=Math.min(horizontal?active.height:active.width,horizontal?target.height:target.width)*.4;
      return {target,primary,cross:Math.abs(horizontal?dy:dx),aligned};
    }).filter(item=>positive?item.primary>3:item.primary< -3);
    const aligned=candidates.filter(item=>item.aligned);
    // Rows never jump diagonally into another shelf. Up/down keep the current column when possible.
    const choices=horizontal?aligned:(aligned.length?aligned:candidates);
    let result=null,score=Infinity;choices.forEach(item=>{const next=Math.abs(item.primary)+item.cross*.65;if(next<score){score=next;result=item.target;}});return result;
  }
  function catalogKind(url) {
    try {
      const path=new URL(url,'https://app.local').pathname;
      if(/^\/archive\/category\/new-films(?:\/|$)/i.test(path))return 'film';
      if(/^\/archive\/series(?:\/|$)/i.test(path))return 'series';
    }catch(_){}
    return '';
  }

  const hubRoutes = {films:'/tv-catalog/films/',series:'/tv-catalog/series/',artists:'/tv-catalog/artists/'};
  const hubShelves = {
    films:[
      ['new','فیلم‌های جدید',[], '/archive/category/new-films/'],
      ['top','فیلم‌های برتر',[], '/page/top-films/'],
      ['featured','فیلم‌های برگزیده'],
      ['categories','دسته‌بندی',['دسته بندی فیلم ها','دسته بندی ها'],'/page/film-categories/','links'],
      ['animation','کارتون و انیمیشن'],
      ['anime','فیلم‌های انیمه',['انیمه های سینمایی']],
      ['three-d','فیلم‌های سه بعدی',['فیلم های 3 بعدی']],
      ['iranian','فیلم‌های ایرانی'],
      ['short','فیلم‌های کوتاه ایرانی'],
      ['classic','فیلم‌های ایرانی قدیمی',['فیلم های قدیمی ایرانی']],
      ['dubbed','فیلم‌های دوبله فارسی'],
      ['kids','مناسب کودکان',['فیلم های مناسب کودکان']],
      ['box-office','باکس آفیس',['باکس افیس']]
    ],
    series:[
      ['new','سریال‌های جدید'],
      ['updated','سریال‌های به‌روز‌شده',['سریال های بروز شده','سریال های به روز شده']],
      ['top','سریال‌های برتر'],
      ['popular','سریال‌های محبوب'],
      ['mini','مینی سریال',['مینی سریال ها']],
      ['finished','سریال‌های به اتمام رسیده',['سریال های تمام شده']],
      ['anime','سریال‌های انیمه'],
      ['iranian','سریال‌های ایرانی'],
      ['dubbed','سریال‌های دوبله فارسی'],
      ['channels','لیست کانال‌ها',['کانال ها'],'/page/channels/','links']
    ],
    artists:[
      ['directors','برترین کارگردان‌ها',['بهترین کارگردان ها','برترین کارگردانان'],'/archive/playlist/show/best-movie-directors-of-all-time/'],
      ['actors','۱۰۰ بازیگر برتر مرد',['100 بازیگر برتر مرد','۱۰۰ بازیگر مرد برتر','صد بازیگر برتر مرد']],
      ['actresses','۵۰ بازیگر برتر زن',['50 بازیگر برتر زن','۵۰ بازیگر زن برتر','پنجاه بازیگر برتر زن']]
    ]
  };
  function catalogLabel(value){
    return str(value).normalize('NFKC').replace(/[يى]/g,'ی').replace(/ك/g,'ک')
      .replace(/[۰-۹٠-٩]/g,d=>String(d.charCodeAt(0)%16))
      .replace(/[\u0610-\u061a\u064b-\u065f\u200b-\u200f\u202a-\u202e\u2066-\u2069]/g,'').replace(/[\s‐‑–-]+/g,'').trim();
  }
  function officialBrowseUrl(value){
    const raw=safePageUrl(value);
    if(!raw)return '';
    try{
      const url=new URL(raw,'https://jack.steve-mcqueen.com');
      return url.origin==='https://jack.steve-mcqueen.com'&&/^\/(?:archive|page|channels?|boxoffice|box-office|categor(?:y|ies)|films?|series|artists?|people|actors?|directors?|genres?|tags?)(?:\/|$)/i.test(url.pathname)
        ?raw:'';
    }catch(_){return '';}
  }
  function browseShelves(group,links){
    const official=new Map();
    for(const link of list(links)){
      if(!link)continue;
      const title=catalogLabel(link.title),url=officialBrowseUrl(link.url);
      if(title&&url&&!official.has(title))official.set(title,url);
    }
    const seen=new Set(), shelves=[];
    for(const [id,title,aliases=[],fallback='',type='cards'] of hubShelves[group]||[]){
      const url=[title,...aliases].map(label=>official.get(catalogLabel(label))).find(Boolean)||fallback;
      if(url&&!seen.has(url)){
        seen.add(url);
        shelves.push({id:group+'-'+id,title,url,group,type});
      }
    }
    if(group==='series'&&!shelves.some(s=>s.id==='series-new')){
      if(!seen.has('/archive/series/')){
        shelves.unshift({id:'series-all',title:'همهٔ سریال‌ها',url:'/archive/series/',group,type:'cards'});
      }
    }
    return shelves;
  }

  function explicitSearch(url) {
    try{return /^\/search(?:\/|$)|^\/archive\/advancedSearch(?:\/|$)/i.test(new URL(url,'https://app.local').pathname);}catch(_){return false;}
  }
  function loadingSkeleton(url, search, collection) {
    let path='';try{path=new URL(url,'https://app.local').pathname;}catch(_){}
    const kind=search?'list':path==='/'?'home':/^\/post\/series\//.test(path)?'series':/^\/post\/film\//.test(path)?'film':path.includes('/user/watchlist')?'watchlist':path.includes('advancedSearch')||path.startsWith('/user/')?'form':'list';
    const block=type=>'<span class="skeleton-block sk-'+type+'"></span>';
    const lines=()=>'<div class="sk-copy">'+block('title')+block('line')+block('line short')+block('line')+'</div>';
    const heading=()=>'<div class="sk-heading">'+block('heading')+'</div>';
    const posters=(count=6,wide=false)=>'<div class="sk-poster-grid'+(wide?' sk-recent-grid':'')+'">'+Array.from({length:count},()=>'<div>'+block('poster')+block('caption')+'</div>').join('')+'</div>';
    const rows=()=>'<div class="sk-latest-list'+(kind==='home'?' home-latest':search?'':' main-catalog')+'">'+Array.from({length:4},()=>'<div class="sk-latest-row">'+block('latest-poster')+lines()+'</div>').join('')+'</div>';
    const sources=()=>heading()+'<div class="sk-filters">'+block('field')+block('field')+'</div>'+Array.from({length:2},()=>'<div class="sk-source">'+block('title')+block('line')+block('line')+block('line short')+'</div>').join('');
    let body='';
    if(kind==='home')body=block('hero')+heading()+posters(4,true)+heading()+posters(5)+heading()+'<div class="sk-series-grid">'+Array.from({length:6},()=>block('banner')).join('')+'</div>'+heading()+rows();
    else if(kind==='film'||kind==='series')body='<div class="sk-detail">'+block('detail-poster')+lines()+'</div>'+(kind==='series'?'<div class="sk-filters">'+block('field')+block('field')+block('field')+'</div>':'')+sources();
    else if(kind==='watchlist')body=heading()+'<div class="sk-filters">'+block('field')+block('field')+'</div>'+posters();
    else if(kind==='form')body=heading()+'<div class="sk-form">'+Array.from({length:4},()=>block('caption')+block('field')).join('')+block('submit')+'</div>';
    else body=heading()+(collection?rows():posters(5));
    return '<section class="loading-skeleton" data-loading-view="'+kind+'" role="status" aria-label="در حال دریافت محتوا"><div aria-hidden="true">'+body+'</div></section>';
  }
  function downloadSkeleton(){return '<div class="loading-skeleton" role="status" aria-label="در حال دریافت وضعیت دریافت‌ها"><div aria-hidden="true">'+Array.from({length:3},()=>'<div class="sk-source"><span class="skeleton-block sk-title"></span><span class="skeleton-block sk-line"></span></div>').join('')+'</div></div>';}
  function mount(win) {
    const doc = win.document, content = doc.getElementById('content'), status = doc.getElementById('status');
    if (!content || !status) return;
    const e = escapeHtml;
    const nav = createNavigation();
    const client = createClient(message => {
      if (!win.RoozNative || typeof win.RoozNative.request !== 'function') throw new Error('bridge');
      win.RoozNative.request(message);
    });
    let authState='unknown',logoutPending=false,lastContentFocus='',lastSidebarFocus='route-home';
    let catalogView='', searchView=false, catalogLayout='grid', collectionView=null;
    let browseLinks=[], browseHomeLoaded=false, shelfObserver=null;
    const shelfCache=new Map();
    let page = null, currentUrl = '/', localMenu = '', menuFocus = '', menuScroll = 0, retryAction = null, editing = null;
    const clickedSubmitters = new WeakMap();
    let loading = false, mutation = false, activeMutation = null, viewGeneration = 0, statusOwner = '';
    let filter = {season:'',quality:'',language:''};
    let sourceOpen=Object.create(null),sourceSamples=Object.create(null),sourceSubtitleOpen=Object.create(null);
    const watchlistSelection={kind:'film',state:'watch'};
    let heroIndex=0,heroPage='';
    let cursorEnabled=false, returnToSettings=false;
    let authOrigin=null,authAwaiting=false,authReturnTarget=null;
    const fileSelections = new Map();
    const queuePoller = createViewPoller(() => client.request('downloads', {}), data => {
      if (localMenu !== 'downloads') return;
      if (!data || !Array.isArray(data.jobs)) throw new Error('وضعیت دریافت‌ها قابل نمایش نیست.');
      const results = doc.getElementById('download-results');
      if (results) {results.innerHTML = renderDownloadJobs(data && data.jobs);results.setAttribute('aria-busy','false');}
      clearStatus('poll');
    }, error => {
      if(localMenu==='downloads'){
        const results=doc.getElementById('download-results');
        if(results){results.setAttribute('aria-busy','false');if(results.querySelector('.loading-skeleton'))results.innerHTML='<p class="muted">وضعیت دریافت‌ها بارگذاری نشد.</p>';}
        if(statusOwner!=='action-error')showError(error,()=>queuePoller.start(),'poll');
      }
    });
    const routes = {
      home:['خانه','/','house'], films:['فیلم‌ها',hubRoutes.films,'clapperboard'],
      series:['سریال‌ها',hubRoutes.series,'tv'], artists:['هنرمندان',hubRoutes.artists,'users-round'], advanced:['جستجوی پیشرفته','/archive/advancedSearch/','sliders-horizontal'],
      lists:['لیست‌های من','/user/watchlist/','bookmark'], updates:['به‌روزرسانی لیست‌ها','/user/watchlist/updates/','bell'],
      categories:['دسته‌بندی‌ها','/page/film-categories/','layout-grid'], top:['فیلم‌های برتر','/page/top-films/','trophy'],
      awards:['جوایز و مراسم','/awards/','award'], channels:['کانال‌ها','/page/channels/','radio'],
      directors:['کارگردانان برتر','/archive/playlist/show/best-movie-directors-of-all-time/','users-round'],
      account:['حساب کاربری','/user/panel/','user-round'], subscription:['اشتراک','/user/vip/','crown'],
      support:['پشتیبانی','/user/support/','headphones'], comments:['دیدگاه‌های من','/user/comments/','message-circle'],
      email:['ایمیل','/user/email/','mail'], password:['تغییر رمز عبور','/user/password/','key-round'],
      invite:['دعوت دوستان','/user/invite/','send'], avatar:['تصویر حساب','/user/avatar/','image'],
      help:['نحوهٔ عملکرد','/page/how-it-works/','circle-help'], terms:['شرایط استفاده','/page/terms-of-use/','file-text']
    };
    const icon = name => '<i data-lucide="' + name + '" aria-hidden="true"></i>';
    function button(label, action, extra, classes) {
      return '<button type="button" data-action="' + action + '"' + (extra || '') + ' class="' + (classes || '') + '">' + label + '</button>';
    }
    function routeButton(key, classes) {
      const route = routes[key]; return button(icon(route[2]) + '<span>' + e(route[0]) + '</span>', 'route', ' data-route="' + key + '" data-focus="route-' + key + '"', classes);
    }
    doc.getElementById('primary-nav').innerHTML = routeButton('home') +
      button(icon('search') + '<span>جستجو</span>','menu',' data-menu="explore" data-focus="menu-explore"') + ['films','series','artists','lists'].map(key => routeButton(key)).join('');
    const settingsNav=doc.getElementById('settings-nav');
    if(settingsNav)settingsNav.innerHTML=button(icon('settings')+'<span>تنظیمات</span>','menu',' data-menu="settings" data-focus="menu-settings"');
    function setView(view){
      if(doc.documentElement)doc.documentElement.setAttribute('data-view',view);
      content.setAttribute('data-view',view);
    }
    function isHomeUrl(url){try{return new URL(url,'https://app.local').pathname==='/';}catch(_){return false;}}
    function icons() {
      if(win.lucide&&win.lucide.createIcons)win.lucide.createIcons({attrs:{width:20,height:20,'stroke-width':1.7}});
    }
    function focusKey() { return doc.activeElement && doc.activeElement.dataset ? doc.activeElement.dataset.focus || '' : ''; }
    function focusTo(key) {
      const targets = Array.from(doc.querySelectorAll('[data-focus]'));
      const target = targets.find(el => el.dataset.focus === key && !el.disabled && (typeof el.getBoundingClientRect!=='function'||el.getBoundingClientRect().width>0)) || content.querySelector('button:not(:disabled),input:not(:disabled),select:not(:disabled),textarea:not(:disabled),[data-scroll-region]') || content;
      target.focus(); if (target.scrollIntoView) target.scrollIntoView({block:'nearest',inline:'nearest'});
    }
    function updateSession(state,reset){
      if(reset)authState='unknown';
      if(state==='authenticated'||state==='guest')authState=state;
      const actions=doc.getElementById('session-actions');if(!actions)return;
      actions.innerHTML=authState==='authenticated'?routeButton('account')+button(icon('log-out')+'<span>خروج از حساب</span>','logout',' data-focus="sidebar-logout"'):authState==='guest'?button(icon('user-round')+'<span>ورود به حساب</span>','login',' data-focus="sidebar-login"'):routeButton('account');
      icons();
    }
    function applyTheme(light){
      if(doc.documentElement)doc.documentElement.setAttribute('data-theme',light?'light':'dark');
      const control=doc.getElementById('theme-mode');if(!control)return;
      control.innerHTML=icon(light?'moon':'sun')+'<span>'+(light?'تم تیره':'تم روشن')+'</span>';
      control.setAttribute('aria-label','تم روشن');control.setAttribute('aria-pressed',String(light));icons();
    }
    function inputChanged(info){
      cursorEnabled=!!(info&&info.cursor);
      const control=doc.getElementById('input-mode');if(!control)return;
      const enabled=!!(info&&info.cursor);control.innerHTML=icon('mouse-pointer-2')+'<span>'+(enabled?'نشانگر روشن':'نشانگر مجازی')+'</span>';control.setAttribute('aria-pressed',String(enabled));icons();
    }
    function showStatus(message, kind, retry, external, auth, owner) {
      statusOwner = owner || 'action'; retryAction = retry || null;
      status.className = 'status visible ' + (kind || '');
      status.innerHTML = '<span>' + e(message) + '</span><div class="row">' +
        (retry ? button('تلاش مجدد','retry',' data-focus="retry"') : '') +
        (auth ? button('ورود به حساب','login',' data-focus="status-login"','primary') : '') +
        (httpsUrl(external) ? button('ادامه در صفحهٔ رسمی','external',' data-url="' + e(httpsUrl(external)) + '" data-focus="external-continue"') : '') + '</div>';
    }
    function clearStatus(owner) { if(owner && statusOwner !== owner)return; statusOwner='';status.className = 'status'; status.textContent = ''; retryAction = null; }
    function showError(error, retry, owner) { if(error.authRequired)updateSession('guest');showStatus(error.message || 'خطایی رخ داد.', 'error', retry, error.externalUrl, error.authRequired, owner || 'action-error'); }
    function setBusy(value,focus) {
      mutation = value;
      const key=focus||(activeMutation&&activeMutation.focus);
      content.querySelectorAll('[data-mutation],form[data-form] button,form[data-form] input,form[data-form] textarea,form[data-form] select').forEach(el => { el.disabled = value;const pending=value&&el.dataset.focus===key;if(pending)el.setAttribute('data-pending','true');else el.removeAttribute('data-pending');el.setAttribute('aria-busy',pending?'true':'false'); });
      content.setAttribute('aria-busy', value ? 'true' : 'false');
    }
    function retireMutation() {
      if(activeMutation)activeMutation.retired=true;
      if(mutation)setBusy(false);
    }
    function mutationRetry(record) {
      return record.action === 'submit' ? () => {clearStatus();focusTo(record.focus);} : () => mutate(record.action,record.payload,record.focus);
    }
    function entry(){
      const railScroll={};
      if(page&&page.tvHub)for(const rail of content.querySelectorAll('[data-shelf-rail]')){
        railScroll[rail.dataset.shelfRail]=rail.scrollLeft;
      }
      return {url:currentUrl,catalogKind:catalogView,searchView,collection:collectionView,
        focus:focusKey(),scroll:content.scrollTop,railScroll};
    }
    function stopShelfPreviews(){
      if(shelfObserver)shelfObserver.disconnect();
      shelfObserver=null;
    }
    async function navigate(url, options) {
      options = options || {}; const valid = safePageUrl(url);
      if (!valid) { showError(new Error('نشانی این صفحه معتبر نیست.')); return; }
      authReturnTarget=null;
      const hub=Object.keys(hubRoutes).find(group=>hubRoutes[group]===valid);
      const nextCollection=options.collection||null;
      const nextCatalog=hub||nextCollection?'':options.catalogKind!==undefined?options.catalogKind:catalogKind(valid);
      const nextSearch=!hub&&!nextCollection&&!nextCatalog&&(options.searchView!==undefined?options.searchView:options.search!=null||!!options.advancedForm||explicitSearch(valid));
      const retainedFilter=options.keepSourceFilter?Object.assign({},filter):null;
      const token = nav.begin(), previous = page ? entry() : null;
      ++viewGeneration;retireMutation();
      const reconcile=activeMutation&&activeMutation.retired&&activeMutation.url===valid?activeMutation:null;
      stopShelfPreviews();queuePoller.stop(); editing = null; loading = true; localMenu = ''; clearStatus();
      setView(isHomeUrl(valid)&&!options.search&&!nextCatalog?'home':'browse');
      content.innerHTML=loadingSkeleton(valid,!!nextCatalog||options.search!=null||!!options.advancedForm,nextCollection);content.scrollTop=0;content.setAttribute('aria-busy','true');
      try {
        if(reconcile){await reconcile.finished;if(!nav.current(token))return;}
        let data = hub ? {url:valid,tvHub:hub} : options.advancedForm ? await client.request('submit',options.advancedForm) :
          await client.request(options.search != null ? 'search' : 'page', options.search != null ? {query:options.search} : {url:valid});
        if (!nav.current(token)) return;
        // A catalog can be served by the same endpoint as advanced search.
        // Never allow that shared form to change the user's selected destination.
        if(nextCatalog&&data&&list(data.forms).some(f=>f.advancedSearch)&&(explicitSearch(data.url||valid)||!list(data.cards).some(c=>c.kind===nextCatalog))){
          const typed='/archive/advancedSearch/?type='+nextCatalog;
          if(new URL(data.url||valid,'https://app.local').searchParams.get('type')!==nextCatalog)data=await client.request('page',{url:typed});
          if(!nav.current(token))return;
        }
        if (!data || typeof data !== 'object') throw new Error('پاسخ صفحه قابل نمایش نیست.');
        if (!options.replace && previous) nav.push(previous);
        if(reconcile&&activeMutation===reconcile)activeMutation=null;
        if(list(data.browseLinks).length){
          const known=new Map(browseLinks.map(link=>[catalogLabel(link.title),link]));
          for(const link of data.browseLinks)if(link&&officialBrowseUrl(link.url))
            known.set(catalogLabel(link.title),link);
          browseLinks=Array.from(known.values());
          if(isHomeUrl(data.url)&&data.requiresLogin!==true)browseHomeLoaded=true;
        }
        if(hub&&!browseHomeLoaded&&!browseLinks.length){
          try{
            const home=await client.request('page',{url:'/'});
            if(!nav.current(token))return;
            browseLinks=list(home&&home.browseLinks);
            browseHomeLoaded=!!home&&!home.requiresLogin&&browseLinks.length>0;
          }catch(_){if(!nav.current(token))return;}
        }
        updateSession(data.authState);currentUrl = hub?valid:safePageUrl(data.url) || valid; page = data; catalogView=nextCatalog;searchView=nextSearch;collectionView=nextCollection; fileSelections.clear(); sourceOpen=Object.create(null);sourceSamples=Object.create(null);sourceSubtitleOpen=Object.create(null); filter = {season:'',quality:'',language:''};
        if(retainedFilter)filter=retainedFilter;
        else if(data.detail&&data.detail.kind==='series'&&list(data.seasons).length){const selected=list(data.seasons).find(s=>s.selected)||data.seasons[0];filter.season=str(selected.id);}
        loading = false; mutation = false; clearStatus(); render(options.focus,options.railScroll);if(!hub)resolveMissingTitles(data);
        if (options.scroll != null) content.scrollTop = options.scroll;
        if(reconcile&&reconcile.error)showError(reconcile.error,mutationRetry(reconcile));
        return token;
      } catch (error) {
        if (!nav.current(token)) return;
        loading = false; content.setAttribute('aria-busy','false');
        if(page){render(previous&&previous.focus,previous&&previous.railScroll);if(previous)content.scrollTop=previous.scroll;}
        else content.innerHTML = '<section class="empty"><h1>محتوا دریافت نشد</h1><p>برای ادامه، دوباره تلاش کنید.</p></section>';
        if(error.authRequired)authReturnTarget={url:valid,focus:options.focus||'',scroll:options.scroll||0,catalogKind:nextCatalog,searchView:nextSearch,collection:nextCollection,menu:''};
        showError(error, () => navigate(valid, options)); icons();
        if (!page) focusTo('retry');
      }
    }
    async function resolveMissingTitles(data) {
      const cards=list(data.cards).concat(list(data.featured),...list(data.sections).map(section=>list(section.cards)));
      const urls=Array.from(new Set(cards.filter(c=>c.titleNeedsLookup===true&&safePageUrl(c.url)).map(c=>c.url)));
      for(let offset=0;offset<urls.length&&page===data&&!loading;offset+=4){
        try{
          const reply=await client.request('titles',{urls:urls.slice(offset,offset+4)});
          if(page!==data||loading)return;
          const titles=reply&&reply.titles||{};
          cards.forEach(card=>{if(typeof titles[card.url]==='string'&&titles[card.url]){card.title=titles[card.url];card.titleNeedsLookup=false;}});
          if(!localMenu)content.querySelectorAll('[data-title-url]').forEach(el=>{
            const title=titles[el.dataset.titleUrl];if(typeof title!=='string'||!title)return;
            el.textContent=title;
            const tile=el.closest('.poster-card,.latest-row,.hero');
            if(tile){const image=tile.querySelector('img');if(image)image.alt=title;const open=tile.matches('.poster-card')?tile:tile.querySelector('.latest-open');if(open)open.setAttribute('aria-label',title);}
          });
        }catch(_){return;}
      }
    }
    function poster(url, title, classes) {
      const src = imageUrl(url);
      return src ? '<img class="' + classes + ' image-pending" src="' + e(src) + '" alt="' + e(title) + '" loading="lazy" decoding="async">' : '<div class="' + classes + ' poster-empty" aria-hidden="true">' + icon('clapperboard') + '</div>';
    }
    function pageButton(title, url, key, classes) {
      const valid = safePageUrl(url);
      return valid ? button(e(title), 'page', ' data-url="' + e(valid) + '" data-focus="' + e(key) + '"', classes) : '';
    }
    function renderWatchlistFilters(){
      return '<section class="watchlist-filters"><div class="segmented" aria-label="نوع عنوان">'+[['film','فیلم'],['series','سریال']].map(([kind,label])=>button(label,'watchlist-filter',' data-kind="'+kind+'" data-focus="list-kind-'+kind+'" aria-pressed="'+(watchlistSelection.kind===kind)+'"',watchlistSelection.kind===kind?'selected':'')).join('')+'</div><div class="segmented" aria-label="نوع لیست">'+[['watch','لیست تماشا'],['favorite','مورد علاقه'],['watched','دیده شده']].map(([state,label])=>button(label,'watchlist-filter',' data-state="'+state+'" data-focus="list-state-'+state+'" aria-pressed="'+(watchlistSelection.state===state)+'"',watchlistSelection.state===state?'selected':'')).join('')+'</div></section>';
    }
    function renderCards(cards,options){
      options=options||{};
      if(!cards.length&&options.id)return '<section class="home-shelf"><h2>'+e(options.title)+'</h2><p class="muted">در حال حاضر عنوانی موجود نیست.</p></section>';
      if(!cards.length)return page.watchlist&&page.watchlist.available?'<div class="empty compact">این لیست در حال حاضر خالی است.</div>':'';
      function tile(card,index){
        const url=safePageUrl(card.url);if(!url)return '';
        const key=(options.id?options.id+'-':'')+'card-'+card.kind+'-'+(card.id||index),wide=card.imageAspect==='landscape';
        const open='<button type="button" class="poster-card" data-action="page" data-url="'+e(url)+'" data-focus="'+e(key)+'" aria-label="'+e(card.title)+'"><div class="poster-wrap'+(wide?' landscape'+(options.id==='updated-series'?' series-banner':''):'')+'">'+poster(card.image,card.title,'poster')+'<span class="poster-open">'+icon('arrow-up-left')+'</span></div><span class="card-title" dir="auto" data-title-url="'+e(url)+'">'+e(card.title)+'</span>'+(card.subtitle?'<span class="card-subtitle">'+e(card.subtitle)+'</span>':'')+'</button>';
        const actions=page.watchlist&&page.watchlist.available?'<div class="card-list-actions">'+[['watch','bookmark','لیست تماشا'],['favorite','heart','مورد علاقه'],['watched','circle-check','دیده شده']].map(([state,glyph,label])=>button(icon(glyph),'card-toggle',' data-item-id="'+e(card.id)+'" data-state="'+state+'" data-mutation data-focus="'+e(key+'-'+state)+'" aria-label="'+label+'" aria-pressed="'+list(card.lists).includes(state)+'"',list(card.lists).includes(state)?'selected':'')).join('')+'</div>':'';
        return '<article class="catalog-tile">'+open+actions+'</article>';
      }
      const wide=cards.filter(c=>c.imageAspect==='landscape'),portraits=cards.filter(c=>c.imageAspect!=='landscape');
      return '<section class="catalog'+(options.id?' home-shelf':'')+'" data-section="'+e(options.id||'catalog')+'"><div class="section-heading"><h2>'+e(options.title||(page.watchlist&&page.watchlist.available?'عناوین این لیست':'برای تماشا'))+'</h2>'+(safePageUrl(options.moreUrl)?button('<span>بیشتر</span>'+icon('chevron-left'),'page',' data-url="'+e(safePageUrl(options.moreUrl))+'" data-focus="more-'+e(options.id)+'"','shelf-more'):'<span class="muted">'+e(cards.length.toLocaleString('fa'))+' عنوان</span>')+'</div>'+(wide.length?'<div class="wide-grid'+(options.id==='updated-series'?' series-updates':options.id==='recent-streams'?' recent-streams':'')+'">'+wide.map(tile).join('')+'</div>':'')+(portraits.length?'<div class="poster-grid">'+portraits.map(tile).join('')+'</div>':'')+'</section>';
    }
    function metadataRow(text){
      text=str(text);
      const glyph=text.includes('دقیقه')?'hourglass':text.includes('منتقد')?'flag':text.includes('از ۱۰')||text.includes('از 10')?'star':text.includes('ژانر')?'drama':text.includes('کشور')?'globe':text.includes('کارگردان')?'user-round':text.includes('ستارگان')||text.includes('بازیگر')?'users-round':'info';
      return '<span class="metadata-row">'+icon(glyph)+'<span>'+e(text)+'</span></span>';
    }
    function renderLatest(cards,title,sizeClass=''){
      const items=list(cards).slice().sort((a,b)=>(a.catalogOrder==null?Infinity:a.catalogOrder)-(b.catalogOrder==null?Infinity:b.catalogOrder));
      if(!items.length)return '';
      return '<section class="catalog latest-catalog'+(sizeClass?' '+sizeClass:'')+'"><div class="section-heading"><h2>'+e(title)+'</h2><span class="muted">'+e(items.length.toLocaleString('fa'))+' عنوان</span></div><div class="latest-list">'+items.map((card,index)=>{
        const url=safePageUrl(card.url);if(!url)return '';
        const key='latest-'+card.kind+'-'+(card.id||index);
        const open=button('','page',' data-url="'+e(url)+'" data-focus="'+e(key)+'" aria-label="'+e('نمایش '+card.title)+'"','latest-open');
        const actions=card.id?'<div class="latest-actions" aria-label="مدیریت لیست‌ها">'+[['watch','bookmark','لیست تماشا'],['favorite','heart','مورد علاقه'],['watched','circle-check','دیده‌ام']].map(([state,glyph,label])=>button(icon(glyph),'card-toggle',' data-item-id="'+e(card.id)+'" data-state="'+state+'" data-mutation data-focus="'+e(key+'-'+state)+'" aria-label="'+e(label)+'" aria-pressed="'+list(card.lists).includes(state)+'"',list(card.lists).includes(state)?'selected':'')).join('')+'</div>':'';
        const votes=list(card.votes).filter(v=>v.id===card.id&&['plike','pdislike'].includes(v.action)).map(v=>button(icon(v.action==='plike'?'thumbs-up':'thumbs-down')+'<span>'+e(v.label)+'</span>','card-vote',' data-item-id="'+e(v.id)+'" data-vote="'+e(v.action)+'" data-mutation data-focus="'+e(key+'-'+v.action)+'" aria-label="'+e((v.action==='plike'?'رأی مثبت: ':'رأی منفی: ')+v.label)+'"','post-vote')).join('');
        return '<article class="latest-row">'+open+poster(card.image,card.title,'latest-poster')+'<div class="latest-copy"><div class="latest-heading"><h3 dir="auto" data-title-url="'+e(url)+'">'+e(card.title)+'</h3>'+(votes?'<div class="latest-votes">'+votes+'</div>':'')+'</div>'+(card.subtitle?'<div class="latest-meta">'+e(card.subtitle)+'</div>':'')+(list(card.metadata).length?'<div class="latest-metadata">'+list(card.metadata).filter(text=>text!==card.subtitle).map(metadataRow).join('')+'</div>':'')+(card.summary?'<p class="latest-summary">'+e(card.summary)+'</p>':'')+actions+'</div></article>';
      }).join('')+'</div></section>';
    }
    function renderBrowse(cards,title){
      if(!cards.length)return '<p class="empty">عنوانی در این بخش پیدا نشد.</p>';
      const rich=cards.every(card=>card.catalog===true);
      const listMode=rich&&catalogLayout==='list';
      const controls=rich?'<div class="catalog-display" aria-label="نوع نمایش">'+button(icon('layout-grid')+'پوسترها','catalog-layout',' data-layout="grid" data-focus="layout-grid" aria-pressed="'+(!listMode)+'"',!listMode?'selected':'')+button(icon('list')+'فهرست','catalog-layout',' data-layout="list" data-focus="layout-list" aria-pressed="'+listMode+'"',listMode?'selected':'')+'</div>':'';
      return controls+(listMode?renderLatest(cards,title,'main-catalog'):renderCards(cards,{title}));
    }
    function renderPagination(){
      const items=list(page.pagination);if(!items.length)return '';
      return '<nav class="pagination" aria-label="صفحه‌بندی">'+items.map((item,index)=>{
        if(item.current)return '<span class="pagination-current" aria-current="page">'+e(item.title)+'</span>';
        if(item.disabled)return '<button type="button" class="pagination-disabled" disabled>'+e(item.title)+'</button>';
        return safePageUrl(item.url)?pageButton(item.title,item.url,'pagination-'+index,'pagination-page'):'<span class="pagination-gap">'+e(item.title)+'</span>';
      }).join('')+'</nav>';
    }
    function renderHero(card) {
      if (!card || !safePageUrl(card.url)) return '';
      return '<section class="hero">' + (imageUrl(card.heroImage || card.image) ? poster(card.heroImage || card.image,card.title,'hero-art') : '') + '<div class="hero-copy"><span class="eyebrow">' + e(card.kind === 'series' ? 'سریال' : card.kind === 'person' ? 'سینما و هنرمندان' : 'فیلم سینمایی') + '</span><h1 dir="auto" data-title-url="' + e(card.url) + '">' + e(card.title) + '</h1>' + (card.subtitle ? '<p class="hero-meta">' + e(card.subtitle) + '</p>' : '') + (card.summary ? '<p class="hero-summary">' + e(card.summary) + '</p>' : '') + button(icon('play')+'<span>جزئیات و پخش</span>','page',' data-url="'+e(safePageUrl(card.url))+'" data-focus="hero-open"','primary') + '</div></section>';
    }
    function renderCarousel(){
      const slides=list(page.featured).filter(c=>safePageUrl(c.url)&&imageUrl(c.heroImage||c.image));
      if(!slides.length)return '';
      if(heroPage!==currentUrl){heroPage=currentUrl;heroIndex=0;}
      heroIndex=(heroIndex%slides.length+slides.length)%slides.length;
      const controls=slides.length>1?button(icon('chevron-right'),'hero-step',' data-direction="-1" data-focus="hero-prev" aria-label="اسلاید قبلی"','hero-arrow hero-prev')+button(icon('chevron-left'),'hero-step',' data-direction="1" data-focus="hero-next" aria-label="اسلاید بعدی"','hero-arrow hero-next')+'<div class="hero-controls"><div class="hero-dots">'+slides.map((slide,index)=>button('<span></span>','hero-dot',' data-index="'+index+'" data-focus="hero-dot-'+index+'" aria-label="'+e('اسلاید '+(index+1)+': '+slide.title)+'" aria-pressed="'+(index===heroIndex)+'"','hero-dot'+(index===heroIndex?' active':''))).join('')+'</div><span class="hero-count">'+e((heroIndex+1).toLocaleString('fa')+' از '+slides.length.toLocaleString('fa'))+'</span></div>':'';
      return renderHero(slides[heroIndex]).replace('<section class="hero">','<section class="hero hero-carousel" role="region" aria-label="کاروسل منتخب‌های سایت">').replace('</section>',controls+'</section>');
    }
    function moveHero(index,focus){
      const count=list(page&&page.featured).filter(c=>safePageUrl(c.url)&&imageUrl(c.heroImage||c.image)).length;
      if(!count||!Number.isFinite(index))return;heroIndex=((index%count)+count)%count;
      const target=doc.getElementById('home-featured');if(target){target.innerHTML=renderCarousel();icons();focusTo(focus||'hero-open');}
    }
    function renderDetail(detail) {
      const labels = {watch:['bookmark','لیست تماشا'],favorite:['heart','مورد علاقه'],watched:['circle-check','دیده‌ام']};
      return '<section class="detail">' + poster(detail.image,detail.title,'detail-poster') + '<div class="detail-copy"><span class="eyebrow">' + e(detail.kind === 'series' ? 'سریال' : detail.kind === 'person' ? 'سینما و هنرمندان' : 'فیلم سینمایی') + '</span><h1 dir="auto">' + e(detail.title) + '</h1>' + (list(detail.metadata).length ? '<div class="metadata">' + list(detail.metadata).map(text=>'<span>'+e(text)+'</span>').join('') + '</div>' : '') + '<p class="summary">' + e(detail.summary) + '</p>' +
        (detail.id && detail.watch ? '<div class="row watch-actions">' + Object.keys(labels).map(state => button(icon(labels[state][0]) + e(labels[state][1]),'toggle',' data-state="'+state+'" data-mutation data-focus="watch-'+state+'" aria-pressed="'+(detail.watch[state] === true)+'"', detail.watch[state] === true ? 'selected' : '')).join('') + '</div>' : '') + '</div></section>';
    }
    function sourceFilters() {
      return '<div class="row source-filters">' + [['season','فصل']].map(([key,label]) => {
        const values = Array.from(new Set(list(page.sources).map(source=>str(source[key])).filter(Boolean)));
        if (!values.length) return '';
        return '<label class="compact-field">'+label+'<select data-filter="'+key+'" data-focus="filter-'+key+'"><option value="">همه</option>'+ values.map(value => {
          const season = key === 'season' && list(page.seasons).find(item=>str(item.id)===value);
          return '<option value="'+e(value)+'"'+(filter[key]===value?' selected':'')+'>'+e(season ? season.label : value)+'</option>';
        }).join('')+'</select></label>';
      }).join('')+'</div>';
    }
    function renderSources() {
      const sources = list(page.sources);
      const visible = sources.map((source,index)=>({source,index})).filter(({source})=>Object.keys(filter).every(key=>!filter[key]||str(source[key])===filter[key]));
      const groups = new Map();
      visible.forEach(item=>{const s=item.source,key=[s.season,s.quality,s.language].map(str).join('\u0001');if(!groups.has(key)) groups.set(key,[]);groups.get(key).push(item);});
      if (!visible.length) return '<p class="empty compact">'+(sources.length ? 'نسخه‌ای با این انتخاب‌ها موجود نیست.' : 'در حال حاضر نسخه‌ای برای تماشا یا دریافت موجود نیست.')+'</p>';
      return Array.from(groups.values()).map((items,groupIndex)=>{
        items=items.slice().sort((a,b)=>(Number(a.source.episode)||0)-(Number(b.source.episode)||0)||a.index-b.index);
        const first=items[0].source, key=String(items[0].index),open=sourceOpen[key]==null?groupIndex===0:sourceOpen[key];
        const season=list(page.seasons).find(item=>str(item.id)===str(first.season));
        const raw=str(first.quality),duration=(raw.match(/\b\d{1,2}:\d{2}(?::\d{2})?\b/)||[])[0]||'',size=(raw.match(/\b\d+(?:\.\d+)?\s*(?:GiB|MiB|GB|MB)\b/i)||[])[0]||'';
        const language=(raw.match(/زبان اصلی|دو زبانه|دوزبانه|صوت دوبله/)||[])[0]||str(first.language);
        let quality=raw,encoder='';
        if(size){const end=raw.indexOf(size)+size.length;encoder=raw.slice(end).trim();quality=raw.slice(0,raw.indexOf(size)).trim();}
        if(duration)quality=quality.replace(duration,'').trim();
        if(language)quality=quality.replace(language,'').trim();
        const title=quality||first.label||'نسخهٔ موجود';
        const badges=[season?season.label:first.season,language,duration,size,encoder].filter(Boolean);
        const heading='<span class="version-label" dir="auto">'+e(title)+'</span><span class="version-badges">'+badges.map(text=>'<span dir="auto">'+e(text)+'</span>').join('')+'</span>'+icon(open?'chevron-up':'chevron-down');
        function sourceButton(item,episodeRow){
          const {source,index}=item,action=sourceAction(source);if(!action)return '';
          const label=episodeRow?(source.kind==='stream'?'پخش آنلاین':source.kind==='download'?'دانلود مستقیم':source.label):source.label;
          const glyph=source.kind==='stream'?'play':source.kind==='subtitle'?'captions':'download',seen=source.kind==='stream'&&sourceWatched(source);
          return button(icon(glyph)+e(label),'source',' data-source="'+index+'" data-mutation data-focus="source-'+index+'"'+(seen?' aria-label="'+e(label+'؛ قبلاً دیده شده')+'"':''),action==='play'?'primary'+(seen?' source-watched':''):'');
        }
        const episodes=new Map(),general=[],subs=[];
        items.forEach(item=>{const s=item.source;if(s.kind==='subtitle'&&s.episode){subs.push(item);return;}if(s.episode){if(!episodes.has(s.episode))episodes.set(s.episode,[]);episodes.get(s.episode).push(item);}else general.push(item);});
        const rows=Array.from(episodes.values()).map(row=>'<div class="version-episode-row"><strong>'+e(str(row[0].source.label).includes('قسمت')?row[0].source.label:'قسمت '+row[0].source.episode)+'</strong><div class="version-actions">'+row.map(item=>sourceButton(item,true)).join('')+'</div></div>').join('');
        return '<section class="version-group">'+button(heading,'source-toggle',' data-group="'+key+'" data-expanded="'+open+'" data-focus="source-group-'+key+'" aria-expanded="'+open+'" aria-controls="version-body-'+key+'"','version-heading')+'<div class="version-body" id="version-body-'+key+'"'+(open?'':' hidden')+'>'+rows+'<div class="version-actions version-extras">'+general.map(item=>sourceButton(item,false)).join('')+(subs.length?button(icon('captions')+'زیرنویس هماهنگ','source-subtitles',' data-group="'+key+'" data-focus="subtitle-'+key+'" aria-expanded="'+!!sourceSubtitleOpen[key]+'"',''):'')+(imageUrl(first.sampleImage)?button(icon('image')+'نمونهٔ کیفیت','source-sample',' data-group="'+key+'" data-focus="sample-'+key+'" aria-expanded="'+!!sourceSamples[key]+'"',''):'')+(first.subtitlePageUrl?pageButton('سایر زیرنویس‌ها',first.subtitlePageUrl,'subtitles-'+key):'')+'</div>'+(sourceSubtitleOpen[key]?'<div class="version-subtitles">'+subs.map(item=>'<div class="version-episode-row"><span>قسمت '+e(item.source.episode)+'</span>'+sourceButton(item,false)+'</div>').join('')+'</div>':'')+(sourceSamples[key]&&imageUrl(first.sampleImage)?'<img class="version-sample" src="'+e(imageUrl(first.sampleImage))+'" alt="نمونهٔ کیفیت این نسخه">':'')+'</div></section>';
      }).join('');
    }

    function renderForms(forms,advancedOnly=false) {
      return forms.map((form,index)=>{
        if(Boolean(form.advancedSearch)!==advancedOnly)return '';
        const fields=list(form.fields);const hasSubmit=fields.some(field=>field.type==='submit');
        const css=advancedOnly?' advanced-form':'';
        return '<section class="panel form-panel'+css+'"><form data-form="'+index+'" autocomplete="off">'+
          (advancedOnly?'':'<h2>'+e(form.title||'فرم')+'</h2>')+'<div class="form-grid">'+
          fields.map((field,fieldIndex)=>renderField(field,index,fieldIndex,advancedOnly)).join('')+
          '</div>'+(!hasSubmit?'<div class="row form-actions"><button type="submit" data-focus="form-'+index+'-submit" class="primary">'+(advancedOnly?icon('search')+' جستجو':'ارسال')+'</button></div>':'')+'</form></section>';
      }).join('');
    }
    function renderField(field,formIndex,index,advanced) {
      const type=str(field.type).toLowerCase(),id='field-'+formIndex+'-'+index,name=e(field.name),label=e(field.label||field.name),value=type==='password'?'':e(field.value);
      const attr=' id="'+id+'" data-field="'+index+'" data-focus="'+id+'" name="'+name+'"'+(field.required?' required':'');
      if(type==='hidden'||type==='button'||type==='reset')return '';
      if(type==='submit')return '<div class="submit-field"><button type="submit" data-submit-index="'+index+'" data-focus="'+id+'" class="primary">'+e(field.label||field.value||'ارسال')+'</button></div>';
      if(type==='file') return '<div class="field"><span>'+label+(field.required?' *':'')+'</span>'+button(icon('paperclip')+'انتخاب فایل','pick-file',' data-form-index="'+formIndex+'" data-field-index="'+index+'" data-focus="'+id+'" data-mutation')+'<span class="file-name muted" data-file-label="'+formIndex+'-'+index+'">فایلی انتخاب نشده است</span></div>';
      if(type==='checkbox'||type==='radio')return '<label class="check-field" for="'+id+'"><input type="'+type+'"'+attr+' value="'+value+'"'+(field.checked?' checked':'')+'><span>'+label+(field.required?' *':'')+'</span></label>';
      let control;
      if(type==='textarea')control='<textarea'+attr+' rows="4">'+value+'</textarea>';
      else if(type==='select')control='<select'+attr+'>'+list(field.options).map(option=>'<option value="'+e(option.value)+'"'+(option.selected?' selected':'')+'>'+e(option.label)+'</option>').join('')+'</select>';
      else control='<input type="'+(['password','text','email','number','search','tel','url','date'].includes(type)?type:'text')+'"'+attr+' value="'+value+'"'+(type==='password'?' autocomplete="new-password"':'')+'>';
      if(advanced&&type==='select'&&list(field.options).length>12){
        return '<div class="field"><label for="'+id+'">'+label+'</label><input type="search" data-option-filter="'+id+'" data-form-index="'+formIndex+'" data-field-index="'+index+'" data-focus="'+id+'-filter" aria-label="پیدا کردن گزینه در '+label+'" placeholder="پیدا کردن گزینه">'+control+'</div>';
      }
      return '<label class="field'+(type==='textarea'?' full':'')+'" for="'+id+'"><span>'+label+(field.required?' *':'')+'</span>'+control+'</label>';
    }
    function renderComments(comments) {
      if(!comments.length)return '';
      return '<section class="comments"><h2>دیدگاه‌ها</h2>'+comments.map((comment,index)=>'<article class="panel comment"><header><strong>'+e(comment.author)+'</strong><span class="muted">'+e(comment.date)+'</span></header><p>'+e(comment.text)+'</p><div class="row">'+list(comment.votes).map((vote,voteIndex)=>button(e(vote.label||vote.action),'vote',' data-comment="'+index+'" data-vote="'+voteIndex+'" data-mutation data-focus="vote-'+index+'-'+voteIndex+'"')).join('')+'</div></article>').join('')+'</section>';
    }
    function renderLinks(links) {
      if(!links.length)return '';
      return '<section class="page-links"><h2>بخش‌های مرتبط</h2><div class="link-grid">'+links.map((link,index)=>{
        const external=link.kind==='external';const url=external?httpsUrl(link.url):safePageUrl(link.url);if(!url)return '';
        return button(e(link.title)+icon(external?'arrow-up-right':'chevron-left'),external?'external':'page',' data-url="'+e(url)+'" data-focus="link-'+index+'"',link.danger?'danger':'');
      }).join('')+'</div></section>';
    }


    function directoryItems(data){
      return list(data.links).filter(item=>item&&item.kind!=='external'&&!item.danger&&
        officialBrowseUrl(item.url)&&item.title).sort((a,b)=>Number(!!b.image)-Number(!!a.image));
    }
    function renderCollectionDirectory(items,people=false){
      return '<div class="collection-directory'+(people?' collection-people':'')+'">'+items.map((item,index)=>{
        const url=safePageUrl(item.url);if(!url||!item.title)return '';
        const artwork=imageUrl(item.image)?poster(item.image,item.title,'directory-image'):icon(people?'user-round':'layout-grid');
        const details=people?list(item.metadata).filter(text=>text!==item.subtitle):[];
        return button('<span class="directory-art">'+artwork+'</span><span class="directory-copy"><strong dir="auto">'+e(item.title)+'</strong>'+
          (item.subtitle?'<span class="directory-description">'+e(item.subtitle)+'</span>':'')+
          details.map(text=>'<span class="directory-description">'+e(text)+'</span>').join('')+'</span>'+
          icon('chevron-left'),'page',' data-url="'+e(url)+'" data-focus="'+(people?'person-':'directory-')+index+'"','directory-row');
      }).join('')+'</div>';
    }
    function previewMarkup(shelf,data){
      const ids=new Set();
      const items=(shelf.type==='links'?directoryItems(data):list(data.cards)).filter(item=>{
        if(!item||!safePageUrl(item.url)||!item.title||ids.has(item.url))return false;
        if(shelf.group==='artists'&&item.kind!=='person')return false;
        ids.add(item.url);return true;
      }).slice(0,10);
      if(!items.length)return '<p class="muted hub-row-message">پیش‌نمایش موجود نیست.</p>';
      return items.map((item,index)=>{
        const id=shelf.id+'-item-'+index;
        const artwork=shelf.type==='links'&&!imageUrl(item.image) ? icon('layout-grid') :
          '<div class="poster-wrap">'+poster(item.image,item.title,'poster')+'</div>';
        return button(artwork+'<span class="card-title" dir="auto">'+e(item.title)+'</span>',
          'page',' data-url="'+e(safePageUrl(item.url))+'" data-focus="'+e(id)+'"','poster-card hub-card');
      }).join('');
    }
    function renderHub(group,focus,railScroll){
      const shelves=browseShelves(group,browseLinks);
      const title=routes[group][0];
      setView('browse');
      content.innerHTML='<header class="page-heading"><h1>'+e(title)+'</h1></header>'+
        shelves.map(shelf=>{
          const data=shelfCache.get(shelf.url);
          const all=button('<span>نمایش همه</span>'+icon('chevron-left'),'collection',
            ' data-url="'+e(shelf.url)+'" data-collection="'+e(shelf.id)+'" data-focus="all-'+e(shelf.id)+'" aria-label="'+
            e('نمایش همه: '+shelf.title)+'"','shelf-more');
          return '<section class="hub-shelf'+(group==='artists'?' hub-people':'')+
            (shelf.type==='links'?' hub-link-shelf':'')+'"><div class="section-heading"><h2>'+e(shelf.title)+'</h2>'+all+
            '</div><div class="hub-rail" data-shelf-rail="'+e(shelf.id)+'"'+
            (data?'':' data-hub-preview="true" aria-busy="true"')+'>'+
            (data?previewMarkup(shelf,data):'<div aria-hidden="true" class="hub-placeholder"></div>')+'</div></section>';
        }).join('');
      content.scrollTop=0;content.setAttribute('aria-busy','false');
      if(railScroll)for(const rail of content.querySelectorAll('[data-shelf-rail]')){
        if(railScroll[rail.dataset.shelfRail]!=null)rail.scrollLeft=railScroll[rail.dataset.shelfRail];
      }
      icons();updateNav();focusTo(focus);
      const generation=viewGeneration;
      const pending=[];
      let active=false;
      async function loadNext(){
        if(active||!pending.length||generation!==viewGeneration)return;
        active=true;
        const rail=pending.shift();
        const shelf=shelves.find(item=>item.id===rail.dataset.shelfRail);
        try{
          if(!shelf)return;
          let data=shelfCache.get(shelf.url);
          if(!data){
            data=await client.request('page',{url:shelf.url});
            if(data&&!data.requiresLogin&&(list(data.cards).length||list(data.links).length))shelfCache.set(shelf.url,data);
          }
          if(generation!==viewGeneration)return;
          rail.innerHTML=previewMarkup(shelf,data||{});
          icons();
        }catch(_){
          if(generation===viewGeneration)rail.innerHTML='<p class="muted hub-row-message">پیش‌نمایش دریافت نشد.</p>';
        }finally{
          if(generation===viewGeneration)rail.setAttribute('aria-busy','false');
          active=false;loadNext();
        }
      }
      const rails=Array.from(content.querySelectorAll('[data-hub-preview]'));
      if(!rails.length)return;
      if(typeof win.IntersectionObserver==='function'){
        shelfObserver=new win.IntersectionObserver(entries=>{
          if(generation!==viewGeneration)return;
          for(const row of entries)if(row.isIntersecting){
            shelfObserver.unobserve(row.target);pending.push(row.target);
          }
          loadNext();
        },{root:content,rootMargin:'220px 0px'});
        rails.forEach(rail=>shelfObserver.observe(rail));
      }else{
        pending.push(...rails);
        loadNext();
      }
    }
    function render(focus,railScroll) {
      ++viewGeneration;stopShelfPreviews();queuePoller.stop(); editing=null; localMenu=''; returnToSettings=false;
      if(page.tvHub){renderHub(page.tvHub,focus,railScroll);return;}
      const detail=page.detail||{}, cards=list(page.cards), forms=list(page.forms), texts=list(page.text);
      const hasDetail=!!detail.title,isWatchlist=!!(page.watchlist&&page.watchlist.available),sections=list(page.sections),hasHome=list(page.featured).length>0||sections.length>0;
      setView(hasHome&&!hasDetail&&!isWatchlist&&!catalogView?'home':hasDetail?'detail':'browse');
      const advanced=!collectionView&&!catalogView&&!isWatchlist&&(searchView||explicitSearch(currentUrl)||forms.some(form=>form.advancedSearch));
      const displayCards=isWatchlist?watchlistCards(cards,watchlistSelection.kind,watchlistSelection.state):catalogView?cards.filter(c=>c.kind===catalogView):cards;
      const latest=displayCards.filter(card=>card.catalog===true);
      const fullCollection=collectionView&&!hasDetail;
      const collectionCards=fullCollection?displayCards.concat(...sections.map(section=>list(section.cards)))
        .filter((card,index,all)=>card&&safePageUrl(card.url)&&card.title&&all.findIndex(item=>item&&item.url===card.url)===index):[];
      let results;
      const catalogLabel=catalogView==='film'?'فیلم‌ها':'سریال‌ها';
      const directory=collectionView&&collectionView.type==='links'?directoryItems(page):[];
      if(fullCollection){
        const people=collectionView.group==='artists';
        results=directory.length?renderCollectionDirectory(directory):
          people?renderCollectionDirectory(collectionCards.filter(card=>card.kind==='person'),true):
          renderLatest(collectionCards.filter(card=>card.kind!=='person'),'عناوین','home-latest collection-media');
      }else if(catalogView&&!hasDetail){
        results=renderBrowse(displayCards,catalogLabel);
      }else if(advanced){
        if(displayCards.length)results=renderBrowse(displayCards,'نتایج جستجو');
        else results='<p class="empty">نتیجه‌ای پیدا نشد.</p>';
      }else if(hasHome||!hasDetail&&!isWatchlist&&latest.length){
        results=renderLatest(latest,'آخرین عنوان‌ها',hasHome?'home-latest':'main-catalog');
      }else{
        results=renderCards(displayCards);
      }
      content.innerHTML=(page.requiresLogin?'<section class="login-panel panel"><div>'+icon('user-round')+'<h2>ورود به حساب کاربری</h2><p>برای دسترسی به این بخش، وارد حساب خود شوید.</p></div>'+button('ورود به حساب','login',' data-focus="content-login"','primary')+'</section>':'')+
        list(page.messages).map(message=>'<div class="site-message '+(message.type==='error'?'error':'')+'">'+e(message.text)+'</div>').join('')+
        (hasDetail?renderDetail(detail):!fullCollection&&!isWatchlist&&list(page.featured).length?'<div id="home-featured">'+renderCarousel()+'</div>':'<header class="page-heading"><h1>'+e(collectionView?collectionView.title:catalogView?catalogLabel:page.title||'روز')+'</h1></header>')+
        (advanced?renderForms(forms,true):'')+
        (hasDetail?'<section class="sources"><div class="section-heading"><h2>لینک‌های دانلود و پخش</h2></div>'+sourceFilters()+'<div id="source-results">'+renderSources()+'</div></section>':'')+
        (!hasDetail&&list(page.sources).length?'<section class="sources"><h2>نسخه‌های موجود</h2>'+sourceFilters()+'<div id="source-results">'+renderSources()+'</div></section>':'')+
        (isWatchlist?renderWatchlistFilters():'')+(!hasDetail&&!isWatchlist&&!fullCollection?sections.slice().sort((a,b)=>(a.id==='recent-streams'?0:1)-(b.id==='recent-streams'?0:1)).map(section=>renderCards(list(section.cards),{id:section.id,title:section.title,moreUrl:section.moreUrl})).join(''):'')+results+
        (texts.length?'<section class="panel official-text" tabindex="0" role="region" aria-label="متن صفحه؛ بالا و پایین برای پیمایش، راست برای فهرست" data-scroll-region data-focus="page-text">'+texts.map(text=>'<p>'+e(text)+'</p>').join('')+'</section>':'')+
        (directory.length||hasHome&&!hasDetail&&!isWatchlist?'':renderLinks(isWatchlist?watchlistLinks(page.links,watchlistSelection.kind,watchlistSelection.state):list(page.links)))+renderForms(forms)+renderComments(list(page.comments))+
        renderPagination()+
        (!hasDetail&&!hasHome&&!cards.length&&!forms.length&&!texts.length&&!list(page.links).length&&!list(page.messages).length&&!page.requiresLogin?'<div class="empty"><p>در این صفحه محتوایی موجود نیست.</p>'+routeButton('advanced','primary')+'</div>':'');
      content.scrollTop=0;content.setAttribute('aria-busy','false');if(mutation)setBusy(true);icons();updateNav(); focusTo(focus);
    }
    function updateNav() {
      let path='';try{path=new URL(currentUrl,'https://app.local').pathname;}catch(_){}
      doc.querySelectorAll('[data-route]').forEach(el=>{
        const route=routes[el.dataset.route],key=el.dataset.route;
        const same=!localMenu&&route&&(collectionView?key===collectionView.group:catalogView?key===(catalogView==='film'?'films':'series'):path===route[1]);
        el.classList.toggle('selected',!!same);
        if(same)el.setAttribute('aria-current','page');else el.removeAttribute('aria-current');
      });
      doc.querySelectorAll('.sidebar [data-menu],.sidebar [data-action="downloads"]').forEach(el=>{
        const target=el.dataset.menu||el.dataset.action;
        const same=target===localMenu||(target==='settings'&&(localMenu==='account'||localMenu==='downloads'))||!localMenu&&target==='explore'&&!catalogView&&(searchView||explicitSearch(currentUrl));
        el.classList.toggle('selected',!!same);if(same)el.setAttribute('aria-current','page');else el.removeAttribute('aria-current');
      });
    }
    function showMenu(name,focus) {
      if(name==='account')returnToSettings=localMenu==='settings';
      if(name==='settings')returnToSettings=false;
      authReturnTarget=null;
      ++viewGeneration;retireMutation();queuePoller.stop(); editing=null; nav.begin();loading=false;if(!localMenu){menuFocus=focusKey();menuScroll=content.scrollTop;}localMenu=name;clearStatus();setView('browse');
      if(name==='settings'){
        const tile=(glyph,label,action,attrs)=>button(icon(glyph)+'<span>'+label+'</span>',action,attrs,'menu-tile');
        content.innerHTML='<header class="page-heading"><h1>تنظیمات</h1></header><div class="menu-grid">'
          +tile('user-round','حساب و اشتراک','menu',' data-menu="account" data-focus="menu-account"')
          +tile('download','دریافت‌ها','downloads',' data-focus="downloads"')
          +tile('sun','تم روشن','theme',' id="theme-mode" data-focus="theme-mode" aria-pressed="false"')
          +tile('mouse-pointer-2','نشانگر مجازی','input-mode',' id="input-mode" data-focus="input-mode" aria-pressed="false"')
          +tile('chevron-down','پیمایش','read-page',' data-focus="read-page"')
          +'</div>';
        content.scrollTop=0;content.setAttribute('aria-busy','false');
        applyTheme(Boolean(doc.documentElement&&doc.documentElement.getAttribute('data-theme')==='light'));
        inputChanged({cursor:cursorEnabled});
        icons();updateNav();focusTo(focus||'menu-account');return;
      }
      const keys=name==='account'?['account','lists','updates','subscription','comments','support','email','password','invite','avatar']:['advanced','categories','top','awards','channels','directors','help','terms'];
      content.innerHTML='<header class="page-heading"><h1>'+ (name==='account'?'حساب و اشتراک':'کشف داستان بعدی')+'</h1></header><div class="menu-grid">'+keys.map(key=>routeButton(key,'menu-tile')).join('')+'</div>'+(name==='account'?'<div class="row section">'+(authState==='authenticated'?button('خروج از حساب','logout',' data-focus="menu-logout"','danger'):button('ورود به حساب','login',' data-focus="menu-login"'))+'</div>':'');
      content.scrollTop=0;icons();updateNav();focusTo(name==='explore'?'search-query':'route-'+keys[0]);
    }
    function renderDownloadJobs(jobs) {
      const labels = {queued:'در صف دریافت',downloading:'در حال دریافت',done:'دریافت کامل شد',error:'دریافت ناموفق',canceled:'لغو شد'};
      if (!list(jobs).length) return '<div class="empty"><p>هنوز درخواستی در فهرست دریافت‌ها نیست.</p></div>';
      function size(value) { const bytes = Math.max(0, Number(value) || 0); return bytes >= 1048576 ? (bytes / 1048576).toFixed(1) + ' MB' : Math.round(bytes / 1024) + ' KB'; }
      return list(jobs).map(job => '<article class="panel download-job"><header><strong>' + e(job.name || 'فایل') + '</strong><span class="muted">' + e(labels[job.state] || job.state) + '</span></header>' +
        (Number(job.total) > 0 ? '<progress aria-label="پیشرفت دریافت" max="' + e(Number(job.total)) + '" value="' + e(Math.max(0, Number(job.bytes) || 0)) + '"></progress>' : '') + '<span class="muted" dir="ltr">' + e(size(job.bytes)) + (Number(job.total) > 0 ? ' / ' + e(size(job.total)) : '') + '</span></article>').join('');
    }
    function showDownloads() {
      returnToSettings=localMenu==='settings';
      ++viewGeneration;retireMutation();queuePoller.stop(); editing=null; nav.begin(); loading=false;
      if (!localMenu) {menuFocus=focusKey();menuScroll=content.scrollTop;} localMenu='downloads'; clearStatus();setView('browse');
      content.innerHTML='<header class="page-heading"><h1>دریافت‌ها</h1></header><div class="row queue-actions">' + button('تازه‌سازی','refresh-downloads',' data-focus="refresh-downloads"') + button('لغو دریافت‌های فعال','cancel-downloads',' data-focus="cancel-downloads"','danger') + '</div><div id="download-results" aria-busy="true">'+downloadSkeleton()+'</div>';
      content.scrollTop=0;content.setAttribute('aria-busy','false');updateNav();focusTo('refresh-downloads');queuePoller.start();
    }
    async function mutate(action,payload,focus) {
      if(mutation||loading||localMenu)return;
      const token=nav.begin();
      const record={action,payload:action==='submit'?null:payload,url:currentUrl,focus,retired:false,settled:false,error:null};
      let finish;record.finished=new Promise(resolve=>{finish=resolve;});activeMutation=record;
      setBusy(true,focus);clearStatus();
      let data;
      try {
        data=await client.request(action,payload);
        if(!data||typeof data!=='object')throw new Error('پاسخ صفحه قابل نمایش نیست.');
      } catch(error) {record.error=error;}
      record.settled=true;finish();
      if(record.retired||!nav.current(token))return;
      if(activeMutation===record)activeMutation=null;
      setBusy(false);
      if(record.error){showError(record.error,mutationRetry(record));focusTo(focus);return;}
      updateSession(data.authState);page=data;currentUrl=safePageUrl(data.url)||currentUrl;fileSelections.clear();clearStatus();render(focus);resolveMissingTitles(data);
    }
    async function signOut(target){
      if(logoutPending)return;logoutPending=true;target.disabled=true;
      try{
        await client.request('logout',{});
        // Cookie removal is global: reconcile even if the user changed views while waiting.
        updateSession('guest');navigate('/',{replace:true});
      }catch(error){showError(error,()=>signOut(target));}
      finally{logoutPending=false;if(target.isConnected)target.disabled=false;}
    }
    async function simpleAction(action,payload,target,success) {
      if(target.disabled)return;const key=focusKey(),token=viewGeneration;
      target.disabled=true;if(target.setAttribute){target.setAttribute('data-pending','true');target.setAttribute('aria-busy','true');}
      try {const data=await client.request(action,payload);if(token!==viewGeneration)return;if(success)success(data);}
      catch(error){if(token===viewGeneration)showError(error,()=>simpleAction(action,payload,target,success));}
      finally{if(target.isConnected){target.disabled=false;if(target.removeAttribute){target.removeAttribute('data-pending');target.setAttribute('aria-busy','false');}if(key&&token===viewGeneration)focusTo(key);}}
    }
    async function submit(formElement,submitter) {
      if(mutation||loading)return;
      const formIndex=Number(formElement.dataset.form),form=list(page.forms)[formIndex]; if(!form)return;
      const fields=list(form.fields),controls=fields.map((_,index)=>formElement.querySelector('[data-field="'+index+'"]'));
      const files=fileSelections.get(form.id)||{};
      const missing=fields.find(field=>field.type==='file'&&field.required&&!(files[field.name]&&files[field.name].fileRef));
      if(missing){showStatus('لطفاً فایل «'+str(missing.label||missing.name)+'» را انتخاب کنید.','error');return;}
      const index=submitter&&submitter.dataset.submitIndex!=null?Number(submitter.dataset.submitIndex):-1;
      const values=serializeFields(fields,controls,files,index);
      formElement.querySelectorAll('input[type="password"]').forEach(input=>{input.value='';});
      if(form.advancedSearch){
        await navigate(routes.advanced[1],{advancedForm:{formId:form.id,values},focus:'form-'+formIndex+'-submit'});
        return;
      }
      await mutate('submit',{formId:form.id,values},submitter?submitter.dataset.focus:'form-'+formIndex+'-submit');
    }
    function back() {
      if(editing){editing.removeAttribute('data-editing');editing=null;return true;}
      if(loading&&page){nav.begin();loading=false;clearStatus();render();return true;}
      if(returnToSettings&&(localMenu==='account'||localMenu==='downloads')){showMenu('settings',localMenu==='account'?'menu-account':'downloads');return true;}
      if(localMenu){localMenu='';if(page){render(menuFocus);content.scrollTop=menuScroll;if(activeMutation&&activeMutation.retired)navigate(currentUrl,{replace:true,focus:menuFocus,scroll:menuScroll,catalogKind:catalogView,searchView,collection:collectionView});}else navigate('/',{replace:true});return true;}
      const previous=nav.back();
      if(previous){navigate(previous.url,{...previous,replace:true});return true;}
      return false;
    }
    async function beginLogin(target){
      if(authAwaiting||target.disabled)return;
      const generation=viewGeneration;
      authOrigin=Object.assign({},authReturnTarget||entry(),{menu:localMenu});authAwaiting=true;
      target.disabled=true;if(target.setAttribute){target.setAttribute('data-pending','true');target.setAttribute('aria-busy','true');}
      try{const data=await client.request('login',{});if(!data||!data.opened)throw new Error('صفحهٔ ورود باز نشد. دوباره تلاش کن.');}
      catch(error){authAwaiting=false;authOrigin=null;if(generation===viewGeneration)showError(error,()=>beginLogin(target));}
      finally{if(target.isConnected){target.disabled=false;if(target.removeAttribute){target.removeAttribute('data-pending');target.setAttribute('aria-busy','false');}}}
    }
    async function authFinished(result){
      if(!authAwaiting)return;
      authAwaiting=false;const origin=authOrigin||entry();authOrigin=null;clearStatus();
      if(!result||!result.authenticated){showStatus('ورود لغو شد.');focusTo(origin.focus);content.scrollTop=origin.scroll||0;return;}
      mutation=false;updateSession('authenticated',true);
      const token=await navigate(origin.url,{replace:true,focus:origin.focus,scroll:origin.scroll,keepSourceFilter:true,catalogKind:origin.catalogKind,searchView:origin.searchView,collection:origin.collection});
      if(origin.menu&&token!==undefined&&nav.current(token))showMenu(origin.menu);
    }
    win.RoozApp={inputChanged,authFinished,receive:response=>client.receive(response),back,playbackReturned:()=>{if(page&&!localMenu&&!loading&&!mutation)navigate(currentUrl,{replace:true,focus:focusKey(),scroll:content.scrollTop,keepSourceFilter:true,catalogKind:catalogView,searchView,collection:collectionView});},authChanged:()=>{mutation=false;updateSession('unknown',true);navigate(currentUrl,{replace:true,catalogKind:catalogView,searchView,collection:collectionView});}};
    doc.addEventListener('click',event=>{
      const clicked=event.target.closest('button');
      if(clicked && clicked.type==='submit' && clicked.form && clicked.form.matches('form[data-form]')) {
        clickedSubmitters.set(clicked.form,clicked);
        setTimeout(() => clickedSubmitters.delete(clicked.form), 0);
      }
      if(event.target.matches('input,textarea,select') && !['checkbox','radio'].includes(event.target.type))editing=event.target;
      const target=event.target.closest('button[data-action]');if(!target||target.disabled)return;
      const action=target.dataset.action;
      if(action==='theme')simpleAction('theme',{},target,data=>applyTheme(data.light===true));
      else if(action==='input-mode')simpleAction('inputMode',{},target,inputChanged);
      else if(action==='read-page'){editing=null;content.focus();clearStatus();}
      else if(action==='route')navigate(routes[target.dataset.route][1]);
      else if(action==='collection'&&page&&page.tvHub){
        const shelf=browseShelves(page.tvHub,browseLinks).find(item=>item.id===target.dataset.collection);
        if(shelf)navigate(shelf.url,{collection:shelf});
      }
      else if(action==='page'){
        const paginating=(target.dataset.focus||'').startsWith('pagination-');
        const options=paginating?{catalogKind:catalogView,searchView,collection:collectionView,replace:Boolean(collectionView)}:{};
        navigate(target.dataset.url,options);
      }
      else if(action==='catalog-layout'){if(['grid','list'].includes(target.dataset.layout)){catalogLayout=target.dataset.layout;render(target.dataset.focus);}}
      else if(action==='hero-step')moveHero(heroIndex+Number(target.dataset.direction),target.dataset.focus);
      else if(action==='hero-dot')moveHero(Number(target.dataset.index),target.dataset.focus);
      else if(action==='watchlist-filter'){if(['film','series'].includes(target.dataset.kind))watchlistSelection.kind=target.dataset.kind;if(['watch','favorite','watched'].includes(target.dataset.state))watchlistSelection.state=target.dataset.state;render(target.dataset.kind?'list-kind-'+target.dataset.kind:'list-state-'+target.dataset.state);}
      else if(action==='card-toggle')mutate('toggle',{itemId:target.dataset.itemId,state:target.dataset.state,pageUrl:currentUrl},target.dataset.focus);
      else if(action==='card-vote')mutate('vote',{itemId:target.dataset.itemId,vote:target.dataset.vote,pageUrl:currentUrl},target.dataset.focus);
      else if(action==='menu')showMenu(target.dataset.menu);
      else if(action==='downloads')showDownloads();
      else if(action==='refresh-downloads')queuePoller.start();
      else if(action==='cancel-downloads')simpleAction('cancelDownloads',{},target,data=>{if(data&&data.canceled){showStatus('لغو دریافت‌های فعال ثبت شد.');queuePoller.start();}else showError(new Error('لغو دریافت‌ها تأیید نشد.'));});
      else if(action==='retry'&&retryAction)retryAction();
      else if(action==='login')beginLogin(target);
      else if(action==='logout')signOut(target);
      else if(action==='external')simpleAction('external',{url:target.dataset.url},target,data=>{if(data&&data.opened)showStatus('صفحهٔ رسمی باز شد.');});
      else if(action==='toggle'&&page&&page.detail)mutate('toggle',{itemId:page.detail.id,state:target.dataset.state,pageUrl:currentUrl},target.dataset.focus);
      else if(action==='vote'&&page){const comment=list(page.comments)[Number(target.dataset.comment)],vote=comment&&list(comment.votes)[Number(target.dataset.vote)];if(vote)mutate('vote',{itemId:vote.id,vote:vote.action,pageUrl:currentUrl},target.dataset.focus);}
      else if(action==='source-subtitles'){sourceSubtitleOpen[target.dataset.group]=!sourceSubtitleOpen[target.dataset.group];const results=doc.getElementById('source-results');if(results){results.innerHTML=renderSources();icons();focusTo(target.dataset.focus);}}
      else if(action==='source-sample'){sourceSamples[target.dataset.group]=!sourceSamples[target.dataset.group];const results=doc.getElementById('source-results');if(results){results.innerHTML=renderSources();icons();focusTo(target.dataset.focus);}}
      else if(action==='source-toggle'){sourceOpen[target.dataset.group]=target.dataset.expanded!=='true';const results=doc.getElementById('source-results');if(results){results.innerHTML=renderSources();icons();focusTo(target.dataset.focus);}}
      else if(action==='source'&&page){const source=list(page.sources)[Number(target.dataset.source)],nativeAction=sourceAction(source);if(nativeAction)simpleAction(nativeAction,{ref:source.ref},target,data=>{if(nativeAction==='play'&&data&&data.opened)showStatus('پخش‌کننده باز شد.');else if(nativeAction==='download'&&data&&data.queued)showStatus('درخواست دریافت به صف دانلود افزوده شد.');else showError(new Error('درخواست تأیید نشد. دوباره تلاش کنید.'),()=>target.click());});}
      else if(action==='pick-file'&&page){
        const formIndex=Number(target.dataset.formIndex),fieldIndex=Number(target.dataset.fieldIndex),form=list(page.forms)[formIndex],field=form&&list(form.fields)[fieldIndex];if(!field)return;
        const sourcePage=page;
        simpleAction('pickFile',{formId:form.id,fieldName:field.name},target,data=>{
          if(page!==sourcePage||!data||!data.fileRef)return;
          const files=fileSelections.get(form.id)||Object.create(null);files[field.name]={fileRef:str(data.fileRef),name:str(data.name)};fileSelections.set(form.id,files);
          const label=content.querySelector('[data-file-label="'+formIndex+'-'+fieldIndex+'"]');if(label)label.textContent=data.name||'فایل انتخاب شد';
        });
      }
    });
    doc.addEventListener('submit',event=>{
      event.preventDefault();
      if(event.target.id==='search-form'){
        const query=doc.getElementById('search-query').value.trim();if(query)navigate('/search/',{search:query});else doc.getElementById('search-query').focus();
      }else if(event.target.matches('form[data-form]'))submit(event.target,chosenSubmitter(event,clickedSubmitters.get(event.target)));
    });
    doc.addEventListener('input',event=>{
      const field=event.target,dataset=field.dataset;
      if(!dataset||!dataset.optionFilter||!page)return;
      const form=list(page.forms)[Number(dataset.formIndex)];
      const spec=form&&list(form.fields)[Number(dataset.fieldIndex)];
      const select=doc.getElementById(dataset.optionFilter);if(!select||!spec)return;
      const value=select.value,query=field.value.trim().toLowerCase();
      select.innerHTML=list(spec.options).filter(option=>option.value===value||str(option.label).toLowerCase().includes(query))
        .map(option=>'<option value="'+e(option.value)+'"'+(option.value===value?' selected':'')+'>'+e(option.label)+'</option>').join('');
    });
    doc.addEventListener('change',event=>{
      const select=event.target;if(!select.dataset.filter)return;
      filter[select.dataset.filter]=select.value;const results=doc.getElementById('source-results');if(results){results.innerHTML=renderSources();icons();}
    });
    doc.addEventListener('load',event=>{if(event.target.tagName==='IMG')event.target.classList.remove('image-pending');},true);
    doc.addEventListener('error',event=>{if(event.target.tagName==='IMG'){event.target.classList.remove('image-pending');event.target.classList.add('image-failed');}},true);
    // At the top screen edge the virtual pointer is over the fixed header,
    // outside #content. Route only those unowned wheel events to the page pane.
    doc.addEventListener('wheel',event=>{
      if(!cursorEnabled||event.defaultPrevented||!Number.isFinite(event.deltaY)||event.deltaY===0)return;
      const target=event.target;
      if(target===content||content.contains&&content.contains(target))return;
      if(target&&target.closest&&target.closest('.sidebar,select,textarea,[data-scroll-region]'))return;
      const maximum=Math.max(0,(content.scrollHeight||0)-(content.clientHeight||0));if(maximum===0)return;
      const unit=event.deltaMode===1?40:event.deltaMode===2?(content.clientHeight||1):1;
      content.scrollTop=Math.max(0,Math.min(maximum,content.scrollTop+event.deltaY*unit));event.preventDefault();
    },{passive:false});
    doc.addEventListener('keydown',event=>{
      if(event.key==='Escape'){if(back())event.preventDefault();return;}
      const active=doc.activeElement;
      if(event.key==='Enter'&&event.repeat){event.preventDefault();return;}
      if(event.key==='Enter'&&active&&active.tagName==='BUTTON'){event.preventDefault();if(!active.disabled)active.click();return;}
      if(event.key==='Enter'&&active&&active.tagName==='INPUT'&&['checkbox','radio'].includes(active.type)){
        event.preventDefault();if(!active.disabled)active.click();return;
      }
      const editable=active&&active.matches('select,textarea,input:not([type="checkbox"]):not([type="radio"]):not([type="file"])');
      if(event.key==='Enter'&&editable&&!editing){editing=active;active.setAttribute('data-editing','true');if(active.tagName!=='SELECT'){event.preventDefault();active.click();const token=viewGeneration;client.request('keyboard',{}).catch(error=>{if(token===viewGeneration)showError(error);});}return;}
      if(!['ArrowUp','ArrowDown','ArrowLeft','ArrowRight'].includes(event.key))return;
      if(editing===active&&editable)return;
            if(active===content || active&&active.dataset&&active.dataset.scrollRegion!==undefined){
        if(event.key==='ArrowDown'||event.key==='ArrowUp'){
          event.preventDefault();const step=Math.max(100,Math.round((content.clientHeight||400)*0.72));
          content.scrollTop=Math.max(0,Math.min(Math.max(0,(content.scrollHeight||0)-(content.clientHeight||0)),content.scrollTop+(event.key==='ArrowDown'?step:-step)));return;
        }
        if(event.key==='ArrowRight'){event.preventDefault();focusTo('route-home');return;}
      }
      if(editing){editing.removeAttribute('data-editing');editing=null;}
      const targets=Array.from(doc.querySelectorAll('button:not(:disabled),input:not(:disabled),select:not(:disabled),textarea:not(:disabled),[data-scroll-region]')).filter(el=>el.getBoundingClientRect().width>0&&el.getBoundingClientRect().height>0);
      if(!targets.length)return;
      if(!targets.includes(active)){event.preventDefault();targets[0].focus();return;}
      const sidebar=typeof active.closest==='function'&&active.closest('.sidebar');
      if(sidebar&&event.key==='ArrowLeft'){event.preventDefault();focusTo(lastContentFocus);return;}
      if(sidebar&&event.key==='ArrowRight'){event.preventDefault();return;}
      const box=active.getBoundingClientRect(),choices=targets.filter(target=>target!==active&&(!sidebar||target.closest('.sidebar'))).map(target=>Object.assign({element:target},target.getBoundingClientRect().toJSON?target.getBoundingClientRect().toJSON():{left:target.getBoundingClientRect().left,top:target.getBoundingClientRect().top,width:target.getBoundingClientRect().width,height:target.getBoundingClientRect().height}));
      const picked=directionalTarget(box,choices,event.key),nearest=picked&&picked.element;
      if(nearest){event.preventDefault();if(event.key==='ArrowRight'&&typeof nearest.closest==='function'&&nearest.closest('.sidebar'))focusTo(lastSidebarFocus);else{nearest.focus();nearest.scrollIntoView({block:'nearest',inline:'nearest'});}}
      else if(event.key==='ArrowRight'&&!sidebar){event.preventDefault();focusTo(lastSidebarFocus);}

    });
    const tvRail=doc.getElementById('tv-rail');
    doc.addEventListener('focusin',event=>{
      const target=event.target;
      const inRail=target&&typeof target.closest==='function'&&target.closest('.sidebar');
      if(tvRail)tvRail.classList.toggle('is-expanded',Boolean(inRail));
      if(target&&target.dataset&&target.dataset.focus){
        if(inRail)lastSidebarFocus=target.dataset.focus;
        else lastContentFocus=target.dataset.focus;
      }
      if(editing&&target!==editing){
        editing.removeAttribute('data-editing');
        editing=null;
      }
    });
    doc.addEventListener('focusout',event=>{
      if(tvRail&&tvRail.contains(event.target)&&!tvRail.contains(event.relatedTarget)){
        tvRail.classList.remove('is-expanded');
      }
    });
    applyTheme(Boolean(doc.documentElement&&doc.documentElement.getAttribute('data-theme')==='light'));
    updateSession('unknown',true);icons();navigate('/',{replace:true});
    win.RoozApp.ready=true;
  }
  return {directionalTarget,browseShelves,watchlistLinks,watchlistCards,escapeHtml,httpsUrl,safePageUrl,imageUrl,safeSourceColor,sourceWatched,sourceAction,serializeFields,chosenSubmitter,createClient,createViewPoller,createNavigation,mount};
});

