// PARKED (REC-51): the tabs add-on of v0.3-14..v0.3-25, kept for its unused drawing code for the Pauses, Breakpoints and
// Events tabs (drawPauses, drawBps, drawEvents). Not loaded by anything. v0.3-26 took over the Eclipse page, whose tabs
// are built into activity-app.js; reuse these functions from there if Ayan decides on those tabs.
// Tabs (1 Dec 2026, Ayan; added in Agent Debug Recorder for IntelliJ, report/ORIGIN.md there): the same recording one
// part per tab, like IntelliJ's Profiler. It sits on top of the one-page view (activity-app.js) without changing it:
// each tab shows one of the page's own parts, full width. A switch at the top goes back to the one-page view.
// Default: tabs for a recording made by watching IntelliJ (mode RECORDED), the one-page view otherwise; the choice is
// remembered where the browser allows it. The drawing code for Pauses, Breakpoints and Events (mockup) stays here,
// unused, until Ayan decides on those tabs.
(function(){
var TABS=[['dg','Communication'],['tl','Timeline'],['lg','Call log'],['rs','Runtime sequence'],['cc','Conclusion'],['pr','Prompt'],['ag','Agent details']];
var tab='dg',on=null,pick=0,evq='',evk={},evOpen={};
try{var sv=localStorage.getItem('adView');if(sv)on=sv==='tabs';var st=localStorage.getItem('adTab');if(st&&TABS.some(function(t){return t[0]===st;}))tab=st;}catch(x){}
function e(t){return String(t==null?'':t).replace(/[&<>"']/g,function(c){return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c];});}
function steps(){return (window.M&&M.steps)||[];}
function t0(){return (window.M&&M.startedAt)||0;}
function rel(ms){if(ms==null)return '';var s=Math.max(0,Math.round((ms-t0())/1000));return Math.floor(s/60)+':'+('0'+s%60).slice(-2);}
function reader(s){var d=s.details||[],k=d.indexOf('--- technical details ---');return k<0?d:d.slice(0,k);}
function tech(s){var d=s.details||[],k=d.indexOf('--- technical details ---');return k<0?[]:d.slice(k+1);}
function byAgent(s){return tech(s).some(function(l){return /^Tool: /.test(l);});}
function shortWhere(w){var m=/([A-Za-z0-9_$]+\.[A-Za-z0-9_$<>]+:-?\d+)$/.exec(w||'');return m?m[1]:w;}
function pauses(){return steps().filter(function(s){return s.kind==='STOP'&&/^Paused at /.test(s.title);});}
function varTable(lines){var h=-1;for(var i=0;i<lines.length;i++)if(/^Variable\s+Type\s+Value$/.test(lines[i])){h=i;break;}
  if(h<0)return null;var head=lines[h],ti=head.indexOf('Type'),vi=head.indexOf('Value'),rows=[];
  for(var j=h+1;j<lines.length;j++){var l=lines[j];if(/^(Session|Thread|Frames|Method): /.test(l)||l.length<vi)break;
    rows.push([l.slice(0,ti).trim(),l.slice(ti,vi).trim(),l.slice(vi)]);}return rows;}
function bar(){var b=document.getElementById('avbar');if(!b){b=document.createElement('nav');b.id='avbar';var top=document.getElementById('top');top.parentNode.insertBefore(b,top.nextSibling);}
  var n={tl:steps().length};
  b.innerHTML='<div class="avtabs">'+(on?TABS.map(function(t){return '<button class="avt'+(t[0]===tab?' on':'')+'" data-t="'+t[0]+'">'+t[1]+(n[t[0]]!=null?'<span class="avn">'+n[t[0]]+'</span>':'')+'</button>';}).join(''):'<span class="avlbl">One page</span>')+'</div>'
    +'<div class="avsw" title="How the recording is shown"><button class="'+(on?'':'on')+'" data-v="page">One page</button><button class="'+(on?'on':'')+'" data-v="tabs">Tabs</button></div>';
  b.onclick=function(ev){var x=ev.target.closest('button');if(!x)return;if(x.dataset.t){tab=x.dataset.t;try{localStorage.setItem('adTab',tab);}catch(y){}}
    if(x.dataset.v){on=x.dataset.v==='tabs';try{localStorage.setItem('adView',on?'tabs':'page');}catch(y){}}apply();};}
function pane(){var p=document.getElementById('avpane');if(!p){p=document.createElement('div');p.id='avpane';document.getElementById('app').appendChild(p);}return p;}
// ---- Pauses: a list on the left, the chosen pause on the right (like the Profiler's Method List with Back Traces)
function drawPauses(p){var P=pauses();if(!P.length){p.innerHTML='<div class="avempty">The program has not paused yet.</div>';return;}
  if(pick>=P.length)pick=P.length-1;var s=P[pick],r=reader(s),rows=varTable(r)||[];
  var fr=(r.filter(function(l){return /^Frames: /.test(l);})[0]||'').slice(8).split(' < ').filter(Boolean);
  var meth=(r.filter(function(l){return /^Method: /.test(l);})[0]||'').slice(8),thr=(r.filter(function(l){return /^Thread: /.test(l);})[0]||'').slice(8);
  p.innerHTML='<div class="avsplit"><div class="avlist"><table class="avt2"><thead><tr><th>#</th><th>Time</th><th>Where it paused</th><th>Thread</th></tr></thead><tbody>'
    +P.map(function(x,i){var rr=reader(x),th=(rr.filter(function(l){return /^Thread: /.test(l);})[0]||'').slice(8);
      return '<tr class="'+(i===pick?'sel':'')+'" data-i="'+i+'"><td class="n">'+(i+1)+'</td><td class="t">'+rel(x.start)+'</td><td class="m">'+e(shortWhere(x.title.slice(10)))+'</td><td>'+e(th)+'</td></tr>';}).join('')
    +'</tbody></table></div><div class="avdet"><div class="avh"><b>'+e(s.title.slice(10))+'</b><span>'+rel(s.start)+(thr?' · '+e(thr):'')+(meth?' · '+e(meth):'')+'</span></div>'
    +'<div class="avsub">Variables <span>'+rows.length+'</span></div>'+(rows.length?'<table class="avt2 vars"><thead><tr><th>Variable</th><th>Type</th><th>Value</th></tr></thead><tbody>'
      +rows.map(function(v){return '<tr><td class="m">'+e(v[0])+'</td><td>'+e(v[1])+'</td><td class="m v">'+e(v[2])+'</td></tr>';}).join('')+'</tbody></table>':'<div class="avempty">No variables were read.</div>')
    +'<div class="avsub">Call stack <span>top first</span></div><ol class="avstack">'+fr.map(function(f,i){var gen=/^\(/.test(f);
      return '<li class="'+(gen?'gen':i===0?'top':'')+'">'+e(gen?f:shortWhere(f))+(gen?'':'<span class="pk">'+e(f.replace(/\.[^.]+\.[^.]+:-?\d+$/,''))+'</span>')+'</li>';}).join('')+'</ol></div></div>';
  p.querySelectorAll('tr[data-i]').forEach(function(tr){tr.onclick=function(){pick=+tr.dataset.i;drawPauses(p);};});}
// ---- Breakpoints: at start, then every change, with who made it
function bpRows(){var R=[];steps().forEach(function(s){var r=reader(s);
  if(/^Breakpoints at start/.test(s.title)){r.forEach(function(l){var m=/^([^:]+): (.*?)( \(disabled\))?$/.exec(l);if(m)R.push({t:s.start,c:'At start',w:m[2],k:m[1],by:'—',on:!m[3]});});return;}
  var own=/^Breakpoint (added|removed|changed): (.*)$/.exec(s.title);if(own){R.push({t:s.start,c:own[1][0].toUpperCase()+own[1].slice(1),w:own[2],k:'Line',by:'You (in IntelliJ)',on:true});return;}
  var seen=r.indexOf('Seen in the IntelliJ debugger:');if(seen<0)return;
  r.slice(seen+1).forEach(function(l){var m=/^\s*Breakpoint (added|removed|changed): (.*)$/.exec(l);if(m)R.push({t:s.end||s.start,c:m[1][0].toUpperCase()+m[1].slice(1),w:m[2],k:'Line',by:'Agent: '+s.title,on:true});});});return R;}
function drawBps(p){var R=bpRows();p.innerHTML=R.length?'<table class="avt2 full"><thead><tr><th>Time</th><th>Change</th><th>Breakpoint</th><th>Kind</th><th>Made by</th></tr></thead><tbody>'
  +R.map(function(b){return '<tr class="'+(b.on?'':'off')+'"><td class="t">'+rel(b.t)+'</td><td><span class="avc '+b.c.toLowerCase().replace(/ .*/,'')+'">'+e(b.c)+'</span></td><td class="m">'+e(b.w)+(b.on?'':' <i>(disabled)</i>')+'</td><td>'+e(b.k)+'</td><td>'+e(b.by)+'</td></tr>';}).join('')+'</tbody></table>'
  :'<div class="avempty">No breakpoints were seen.</div>';}
// ---- Events: everything recorded, filterable (like the Profiler's Events tab)
function drawEvents(p){var K={};steps().forEach(function(s){K[s.kind]=1;});var kinds=Object.keys(K);
  var L=steps().map(function(s,i){return {s:s,i:i};}).filter(function(x){var s=x.s;if(evk[s.kind]===false)return false;
    return !evq||(s.title+' '+(s.details||[]).join(' ')).toLowerCase().indexOf(evq.toLowerCase())>=0;});
  p.innerHTML='<div class="avtool"><input id="avq" placeholder="Filter" value="'+e(evq)+'">'+kinds.map(function(k){return '<label><input type="checkbox" data-k="'+k+'"'+(evk[k]===false?'':' checked')+'>'+k.toLowerCase()+'</label>';}).join('')+'<span class="avcount">'+L.length+' of '+steps().length+'</span></div>'
    +'<table class="avt2 full ev"><thead><tr><th>#</th><th>Time</th><th>Duration</th><th>Source</th><th>Kind</th><th>Status</th><th>Event</th></tr></thead><tbody>'
    +L.map(function(x){var s=x.s,o=evOpen[x.i];return '<tr data-i="'+x.i+'" class="'+(o?'open':'')+'"><td class="n">'+(x.i+1)+'</td><td class="t">'+rel(s.start)+'</td><td class="t">'+(s.ms?(s.ms>=1000?(s.ms/1000).toFixed(1)+' s':s.ms+' ms'):'')+'</td><td>'+(byAgent(s)?'Agent':'IntelliJ')+'</td><td>'+s.kind.toLowerCase()+'</td><td><span class="avs '+String(s.status).toLowerCase()+'">'+e(s.status)+'</span></td><td class="ti">'+e(s.title)+'</td></tr>'
      +(o?'<tr class="avx"><td colspan="7"><pre>'+e((s.details||[]).join('\n'))+'</pre></td></tr>':'');}).join('')+'</tbody></table>';
  var q=p.querySelector('#avq');q.oninput=function(){evq=q.value;drawEvents(p);var n=p.querySelector('#avq');n.focus();n.setSelectionRange(n.value.length,n.value.length);};
  p.querySelectorAll('input[data-k]').forEach(function(c){c.onchange=function(){evk[c.dataset.k]=c.checked;drawEvents(p);};});
  p.querySelectorAll('tr[data-i]').forEach(function(tr){tr.onclick=function(){evOpen[tr.dataset.i]=!evOpen[tr.dataset.i];drawEvents(p);};});}
// The body classes say which part is shown; they are set before the page draws, so every part is measured (its
// message arrow, its widths) as it is shown, not while hidden (Ayan, 1 Dec 16:34: the arrow was cut short in a tab).
function classes(){if(on===null&&window.M)on=M.mode==='RECORDED';document.body.classList.toggle('av',!!on);
  TABS.forEach(function(t){document.body.classList.toggle('av-'+t[0],!!on&&tab===t[0]);});
  if(on){if(tab==='rs')window.rsFolded=false;if(tab==='dg'||tab==='lg'){window.p1Folded=false;window.lgFolded=false;}if(tab==='ag')window.agFolded=false;if(tab==='pr')window.promptAll=true;if(tab==='cc')window.finOpen=true;if(tab==='tl')window.tlFolded=false;}}
// After a tab or view change: forget the drawn arrow, so the page measures and draws it again in the part now shown.
function apply(){classes();window.mfKey=null;window.lastRowKey=null;if(window.draw)window.draw(window.__T);}
// The diagram's place and size change without a tab click too (the tool window is dragged higher or wider, the IDE
// window is resized, the view is switched): the page keeps its message arrow as long as the message is the same, so
// the arrow is dropped whenever the diagram is not where it was when the arrow was drawn (Ayan, 1 Dec 16:34).
var stageAt='';
function stageKey(){var s=document.getElementById('stage');if(!s)return '';var r=s.getBoundingClientRect();
  return Math.round(r.left)+','+Math.round(r.top-(document.scrollingElement?-document.scrollingElement.scrollTop:0))+','+Math.round(r.width)+','+Math.round(r.height);}
function after(){bar();stageAt=stageKey();var top=document.getElementById('top');if(top)document.documentElement.style.setProperty('--avtop',top.offsetHeight+'px');
  var p=pane();p.innerHTML='';if(!on)return;if(tab==='pa')drawPauses(p);else if(tab==='bp')drawBps(p);else if(tab==='ev')drawEvents(p);}
var orig=window.draw;window.draw=function(T){if(window.__avIn)return orig.apply(this,arguments);window.__avIn=true;
  try{classes();if(stageKey()!==stageAt)window.mfKey=null;var r=orig.apply(this,arguments);after();return r;}finally{window.__avIn=false;}};
// In a report the page has already drawn its model before this script runs (both are in one script): draw it again.
if(window.M)apply();
})();
