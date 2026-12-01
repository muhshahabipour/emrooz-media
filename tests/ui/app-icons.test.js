const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const assets=path.resolve(__dirname,'../../app/src/main/assets'),registry=require(path.join(assets,'lucide.min.js')).icons;
const js=fs.readFileSync(path.join(assets,'ui.js'),'utf8'),html=fs.readFileSync(path.join(assets,'index.html'),'utf8');
const names=new Set();
for(const m of html.matchAll(/data-lucide="([a-z0-9-]+)"/g))names.add(m[1]);
for(const m of js.matchAll(/icon\(([^)]*)\)/g))for(const s of m[1].matchAll(/'([a-z0-9-]+)'/g))if(s[1]!=='plike')names.add(s[1]);
for(const m of js.matchAll(/:\['[^']*','[^']*','([a-z0-9-]+)'\]/g))names.add(m[1]);
for(const m of js.matchAll(/(?:watch|favorite|watched):\['([a-z0-9-]+)'/g))names.add(m[1]);
for(const m of js.matchAll(/\['(?:watch|favorite|watched)','([a-z0-9-]+)','[\u0600-\u06ff]/g))names.add(m[1]);
for(const block of ['const glyph=text.includes','const glyph=source.kind']){const start=js.indexOf(block),end=js.indexOf(';',start);for(const m of js.slice(start,end).matchAll(/'([a-z0-9-]+)'/g))if(!['stream','subtitle'].includes(m[1]))names.add(m[1]);}
test('all application icon bindings resolve to bundled Lucide vectors',()=>{
 assert.ok(names.size>=35,'Audit must cover navigation, metadata and content actions');
 for(const name of names){const key=name.replace(/(^|-)([a-z0-9])/g,(_,dash,c)=>c.toUpperCase());assert.ok(registry[key],name+' has no bundled vector and would disappear in the app');}
 console.log('Audited '+names.size+' unique application icon bindings');
});
