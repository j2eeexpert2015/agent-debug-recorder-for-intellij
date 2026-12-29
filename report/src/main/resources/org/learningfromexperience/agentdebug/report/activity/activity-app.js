// Agent Activity and the HTML report: one page drawn from one model (ActivityApp.java). Live in Eclipse, adUpdate(model)
// is called on every change; in a report the final model is embedded (AD_MODEL) and drawn at its end, or at an earlier
// moment during a replay.
var finOpen=true,tcFolded=false,p1Folded=false,rsFolded=true,promptAll=false,agFolded=true;   // 1 Dec 11:03 (Ayan): Runtime sequence and Agent details start folded
var D=null, M=null, follow=true, lastKey=null, T0=0, prevSumKey='';
var TECH='--- technical details ---';
function epochOf(s){var t=s?Date.parse(s):NaN;return isNaN(t)?0:t;}
function table(lines){var rows=[],hdr=null;
  for(var i=0;i<lines.length;i++){var l=lines[i];
    if(/^Variable\s+Type\s+Value/.test(l)){hdr=[l.indexOf('Type'),l.indexOf('Value')];if(/^[-=\s]+$/.test(lines[i+1]||'')&&(lines[i+1]||'').trim())i++;continue;}
    if(!hdr||!l.trim())continue;
    if(/^[A-Za-z_$][\w$.\[\]]*\s{2,}/.test(l))rows.push([l.slice(0,hdr[0]).trim(),l.slice(hdr[0],hdr[1]).trim(),l.slice(hdr[1]).trim()]);
    else if(rows.length)rows[rows.length-1][2]+='\n'+l;}
  rows.forEach(function(r){r[2]=r[2].replace(/\n+$/,'');});return rows;}
function frameOf(f){var m=(f||'').trim().match(/^(?:.*\.)?([\w$]+)\.([\w$<>]+):(\d+)$/);return m?{cls:m[1],method:m[2],line:+m[3]}:null;}
function build(m){
  var d={model:m,steps:[],title:'Debugging session',request:m.request||'',agent:{client:m.client||'',model:m.model||'',skill:m.skill||'',effort:m.effort||''},
    analysis:null,conclusion:m.conclusion||'',cleanup:m.cleanup||[],finish:null,outcome:m.outcome||null};
  T0=m.startedAt||0;
  try{d.analysis=m.analysis||null;}catch(x){d.analysis=null;}
  (m.steps||[]).forEach(function(s,i){
    var lines=[].concat.apply([],(s.details||[]).map(function(l){return String(l).split('\n');})),k=lines.indexOf(TECH),reader=k<0?lines:lines.slice(0,k),tech=k<0?[]:lines.slice(k+1),args={};
    tech.forEach(function(l){var x=l.match(/^(\w+): ([\s\S]*)$/);if(x)args[x[1]]=x[2];});
    var st0=s.start?s.start:(s.end?s.end-Math.max(0,s.ms||0):T0);   // no start recorded: from its end and duration
    var o={n:i+1,kind:s.kind,status:s.status,title:s.title||'',ms:s.ms||0,start:st0-T0,end:s.status==='RUNNING'||!s.end?null:s.end-T0,
      tool:args.Tool||'',args:args,reader:reader,
      src:tech.filter(function(l){return /^Source: /.test(l);}).map(function(l){return l.slice(8);})};   // REC-224: every source line
    if(o.end!=null&&o.end<o.start)o.end=o.start;
    if(s.kind==='STOP'&&/^Paused/.test(o.title)){
      var th=reader.filter(function(l){return l.indexOf('Thread: ')===0;})[0],fr=reader.filter(function(l){return l.indexOf('Frames: ')===0;})[0];
      o.thread=th?th.slice(8):'';o.frames=fr?fr.slice(8).split('<').map(function(x){return x.trim();}).filter(Boolean):[];
      var top=frameOf(o.frames[0]);if(top){o.cls=top.cls;o.method=top.method;o.line=top.line;}o.vars=table(reader);}
    if(s.kind==='STOP'&&/^Program ended/.test(o.title))o.ended=true;
    if(s.kind==='INSPECT')o.fields=table(reader);
    if(s.kind==='LAUNCH'&&o.end!=null){var c=o.title.lastIndexOf(': ');if(c>0)d.title=o.title.slice(c+2).trim();}
    d.steps.push(o);});
  if(m.finishedAt)d.finish=Math.max(0,m.finishedAt-T0);
  return d;}
function nowT(){if(D&&D.finish!=null)return D.finish;   // finished: the clock stops at the finish
  return M&&M.live?Math.max(0,Date.now()-T0):lastStepEnd();}
function lastStepEnd(){var t=0;(D?D.steps:[]).forEach(function(s){t=Math.max(t,s.end!=null?s.end:s.start);});return t;}
function an(){return D&&D.analysis?D.analysis:{};}
function adCall(name,a,b){if(typeof window.adAction!=='function'){adToast('Not available in the report');return false;}
  try{adToast(window.adAction(name,a===undefined?'':String(a),b===undefined?'':String(b))||'');}catch(x){adToast('Failed: '+x);}return false;}
function adToast(text){var t=document.getElementById('toast');if(!t)return false;t.textContent=text||'';clearTimeout(adToast.k);if(text)adToast.k=setTimeout(function(){t.textContent='';},4000);return false;}
function adGo(e,cls,line){if(e){e.preventDefault();e.stopPropagation();}return adCall('open',cls,line);}
function srcLink(cls,line,label,n){return M&&M.live?'<a href="#" class="srcl" title="'+(n?esc(lnTip(lnClass(cls),line,n,'Open in the editor')):'Open in the editor')+'" onclick="return '+(n?'lnOpen(event,\'open\',':'adGo(event,')+'\''+esc(cls).replace(/'/g,'')+'\','+(+line||0)+(n?','+n:'')+')">'+esc(label)+'</a>':esc(label);}
var clearedId=null,lastModel=null;
function clearHere(){endClose();clearedId=M.id;rplStop();RPL.on=false;RPL.i=-1;openId=null;D=null;sheet();draw(0);window.scrollTo(0,0);}
function showHere(){clearedId=null;var m=lastModel;M=null;if(m)adUpdate(m);}
// REC-232 (Ayan, 21 Dec 23:21): in IntelliJ, Clear and Show the last one again also tell the plugin, which keeps the
// cleared investigation for every view of the project (tool window, editor tab, window) and for the status line above
function clearView(){if(!M||!M.id)return false;var id=M.id;clearHere();if(isIJ()&&window.adAction)window.adAction('viewCleared',id);return false;}
function showLast(){var was=clearedId;showHere();if(isIJ()&&was&&window.adAction)window.adAction('viewShown',was);return false;}
// from the plugin: another view was cleared or shown again; a view opened later is told before its first update
function adCleared(id){if(!id||(M&&M.id!==id))return;if(D)clearHere();else clearedId=id;}
function adShowLast(){if(clearedId)showHere();}
// Host wording (added in Agent Debug Recorder for IntelliJ, 1 Dec 2026; report/ORIGIN.md there). A model recorded by
// watching IntelliJ IDEA's own debugger (mode RECORDED) names IntelliJ's parts instead of the Eclipse plugin's, says
// nothing about a cleanup the recorder never does, and offers no Stop button: the recorder never controls the debugger.
function isIJ(){return !!(M&&M.mode==='RECORDED');}
// In IntelliJ a launch the agent asked for is a tool call; only the debugger's own event says the program started.
function agentCall(s){return !!(s&&s.tool);}
// Breakpoints in place: the active ones at start, then every added or removed one, as its own step or, when the
// agent's breakpoint call made it, as a 'Breakpoint added: ...' line inside that call ("Seen in the IntelliJ debugger").
function bpCount(L){var n=0;L.forEach(function(s){var m=/^Breakpoints at start: (\d+)/.exec(s.title);if(m){n+=+m[1];return;}
  [s.title].concat((s.reader||[]).map(function(l){return String(l).trim();})).forEach(function(t){
    if(/^Breakpoint added/.test(t))n++;else if(/^Breakpoint removed/.test(t))n=Math.max(0,n-1);});});return n;}
function realLaunch(s){return s.kind==='LAUNCH'&&s.status!=='FAILED'&&(!isIJ()||!agentCall(s));}
function hostText(t){if(!isIJ())return t;return String(t).replace(/Agentic Debugger for Eclipse/g,'IntelliJ IDEA')
  .replace(/Bridge &#183; JDT debugger/g,'IntelliJ IDEA debugger').replace(/stdio (&#183;|\u00b7) JSON-RPC/g,'built-in &#183; HTTP')
  .replace(/Eclipse plugin/g,'Debugger').replace(/JDT debugger/g,'debugger');}
function hostLinks(){var ij=isIJ();HOPN.plugin=ij?'debugger':'plugin';
  LINK['mcp>plugin']=ij?'tool call':'Bridge';LINK['plugin>mcp']=ij?'result':'Bridge';LINK['plugin>vm']=ij?'debugger':'JDT debugger';LINK['vm>plugin']=ij?'debugger event':'JDT event';}
// 0.5.6 (Ayan, 19 Dec 2026: tabs and rows in the live view, above all in a separate window, sometimes ignored a click
// while the agent was working). A click counts only when the mouse button is pressed and released on the same element,
// and an update that arrives in between rebuilds the tabs, the Timeline's rows or the call log. So while the left
// button is down in the live view, IntelliJ's updates and the clock's redraw wait, and the newest one is drawn right
// after the click (setTimeout 0). Never more than 1.5 s: a longer press (selecting text) and a release outside the
// view (pointerup never comes) let updates through as before; losing the window's focus ends the wait at once.
// Only IntelliJ's updates wait: what you do yourself (Play, the slider, a tab, a row) draws at once, and a report,
// which gets no updates, is unchanged.
var PRESS={on:false,at:0,m:null};
function pressHeld(){return PRESS.on&&Date.now()-PRESS.at<1500;}
function pressEnd(){PRESS.on=false;var m=PRESS.m;PRESS.m=null;
  if(m)setTimeout(function(){if(pressHeld()){if(!PRESS.m)PRESS.m=m;return;}adUpdate(m);},0);}
document.addEventListener('pointerdown',function(ev){if(ev.button===0&&M&&M.live){PRESS.on=true;PRESS.at=Date.now();}},true);
document.addEventListener('pointerup',pressEnd,true);document.addEventListener('pointercancel',pressEnd,true);
window.addEventListener('blur',pressEnd);
function adUpdate(m){if(pressHeld()){PRESS.m=m;return;}PRESS.m=null;
  lastModel=m;noticeWatch(m);
  if(clearedId&&!m.none&&m.id===clearedId){M=m;D=null;draw(0);return;}   // cleared: wait for the next investigation
  clearedId=null;
  var newId=!M||M.id!==m.id;M=m;hostLinks();D=m.none?null:build(m);
  if(newId){if(typeof CV_NET!=='undefined')CV_NET={};TLF={on:{},q:''};var _q=document.getElementById('tlfq');if(_q)_q.value='';if(isIJ()){avChosen=false;avOn=false;avTab='tl';}avPos={};avBottom={};TLS.stick={tl:true,ad:true,op:true};TLS.run=false;TLS.anim=0;endClose();finOpen=true;userScrolled=false;lastKey=null;promptAll=false;openId=null;hlKey=null;RPL.on=false;RPL.i=-1;rplStop();lastRowKey=null;seenRows=0;prevSumKey='';var a=document.getElementById('app');if(a)a.innerHTML='';}
  if(!RPL.on)draw(nowT());}

function il(s){return esc(s).replace(/`([^`]+)`/g,'<code>$1</code>');}
function esc(s){return String(s==null?'':s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');}
function clk(ms){var s=Math.max(0,Math.floor(ms/1000));return Math.floor(s/60)+':'+(s%60<10?'0':'')+s%60;}
// Whole seconds are rounded once, before minutes are split off: 239.6 s is "4 min 0 s", never "3 min 60 s" (Ayan, 2 Dec 13:01)
function dur(ms){ms=Math.round(ms);if(ms<1000)return ms+' ms';var s=ms/1000;if(s<9.95)return s.toFixed(1)+' s';s=Math.round(s);if(s<60)return s+' s';if(s>=3600)return Math.floor(s/3600)+' h '+Math.floor(s%3600/60)+' min';return Math.floor(s/60)+' min '+s%60+' s';}
function bpKey(a){return (a.typeName||'').split('.').pop()+':'+a.lineNumber;}
// OPEN-85 (30 Nov): the agent's breakpoints that Eclipse kept out of a class generated at runtime (a Spring proxy has
// no line numbers). The MCP server writes one reader line per class into the step whose reply carried it
// (ReportEvent.SKIPPED_GENERATED); shown under the breakpoints in Preparation and under the call in All tool calls.
var SKIP_PRE='Breakpoints not placed in a generated class: ';
function skipsOf(s){var out=[];(s.reader||[]).forEach(function(l){if(l.indexOf(SKIP_PRE)!==0)return;
  var m=l.slice(SKIP_PRE.length).match(/^(\S+) \(lines? ([\d, ]+);/);if(!m)return;
  out.push({gen:m[1],base:m[1].split('$')[0],lines:m[2].split(',').map(function(x){return x.trim();}).filter(Boolean)});});return out;}
function skipsSeen(st){var out=[];st.seen.forEach(function(s){if(st.done(s))out=out.concat(skipsOf(s));});return out;}
function skipNote(k,n){return '<span class="skip">&#8627; Not placed in <span class="m">'+esc(k.gen)+'</span>, a class generated at runtime (it has no line numbers). The real <span class="m">'+esc(k.base)+'</span> has '+(n===1?'the breakpoint':n===2?'both breakpoints':'all '+n+' breakpoints')+'. <span class="tag obs">OBSERVED</span></span>';}
function md(t){var h='',list=[],code=null,rows=null;
  // Markdown as agents write it (1 Dec 2026, IntelliJ): headings, lists, fenced code and tables, besides inline code and bold.
  function il(x){return esc(x).replace(/`([^`]+)`/g,'<code>$1</code>').replace(/\*\*([^*]+)\*\*/g,'<b>$1</b>').replace(/\*([^*]+)\*/g,'<i>$1</i>');}
  // REC-269: lists inside lists by their indentation, a number that goes on after other text, a line that belongs to an item
  function endList(){while(list.length)h+='</li></'+list.pop().t+'>';}
  function cells(l){return l.trim().replace(/^\|/,'').replace(/\|$/,'').split('|').map(function(c){return c.trim();});}
  function endTable(){if(!rows)return;var head=rows[0],body=rows.slice(1);
    h+='<div class="mdtw"><table class="mdt"><thead><tr>'+head.map(function(c){return '<th>'+il(c)+'</th>';}).join('')+'</tr></thead><tbody>'
      +body.map(function(r){return '<tr>'+r.map(function(c){return '<td>'+il(c)+'</td>';}).join('')+'</tr>';}).join('')+'</tbody></table></div>';rows=null;}
  t.split('\n').forEach(function(l){var m;
    if(code!==null){if(/^\s*```/.test(l)){h+='<pre class="mdc">'+esc(code.join('\n'))+'</pre>';code=null;}else code.push(l);return;}
    if(/^\s*```/.test(l)){endList();endTable();code=[];return;}
    if(/^\s*\|.*\|\s*$/.test(l)){endList();if(/^\s*\|?[\s:|-]+\|?\s*$/.test(l)&&/-/.test(l)){return;}(rows=rows||[]).push(cells(l));return;}
    endTable();
    if(m=l.match(/^#{1,4} (.*)/)){endList();h+='<h4>'+il(m[1])+'</h4>';}
    else if(m=l.match(/^(\s*)(?:(\d+)[.)]|[-*])\s+(.*)/)){var ind=m[1].replace(/\t/g,'    ').length,tag=m[2]?'ol':'ul',top=list[list.length-1];
      while(list.length>1&&top.i>ind+1){h+='</li></'+list.pop().t+'>';top=list[list.length-1];}
      if(top&&ind<=top.i+1&&top.t!==tag){h+='</li></'+list.pop().t+'>';top=null;}
      if(top&&ind<=top.i+1)h+='</li>';else{h+='<'+tag+(m[2]&&+m[2]>1?' start="'+m[2]+'"':'')+'>';list.push({t:tag,i:ind});}
      h+='<li>'+il(m[3]);}
    else if(l.trim()){if(list.length&&/^\s{2,}\S/.test(l)){h+='<p>'+il(l.trim())+'</p>';return;}endList();h+='<p>'+il(l)+'</p>';}});
  if(code!==null)h+='<pre class="mdc">'+esc(code.join('\n'))+'</pre>';
  endTable();endList();return h;}
// ---------- state at time T ----------
function state(T){
  var S=D.steps, seen=S.filter(function(s){return s.start<=T;});
  var done=function(s){return s.end!=null&&s.end<=T;};
  var running=seen.filter(function(s){return !done(s);});
  // an open call stops being "now" once a later call starts; IntelliJ's own launch, build and indexing steps (actKind,
  // Agent Debug Recorder for IntelliJ v0.3-31) run alongside it and do not replace it
  var calls0=seen.filter(function(s){return !actKind(s);}),newest=calls0.length?calls0[calls0.length-1]:null, cur=newest&&!done(newest)?newest:null;
  var program=null,where=null,pauses=[],bps={},resumes=[];
  seen.forEach(function(s){if(!done(s))return;
    if(s.kind==='BREAKPOINT'&&s.tool==='set_breakpoint')bps[bpKey(s.args)]=s.args.purpose||'';
    if(realLaunch(s))program='running';
    if(s.kind==='STOP'&&s.cls){program='paused';where=s.cls+'.'+s.method+':'+s.line;pauses.push(s);}
    if(s.kind==='STEP'){program='running';where=null;resumes.push(s);}
    if(s.kind==='CLEANUP'){program='ended';}});
  if(seen.some(function(s){return s.ended&&done(s);}))program='ended';
  var fin=D.finish!=null&&T>=D.finish, lastEnd=0;seen.forEach(function(s){if(done(s))lastEnd=Math.max(lastEnd,s.end);});
  if(M&&M.live&&!RPL.on&&M.program){program=M.program==='PAUSED'?'paused':M.program==='RUNNING'?'running':'ended';if(M.programWhere)where=M.programWhere;}
  return {T:T,seen:seen,done:done,cur:cur,program:program,where:where,pauses:pauses,bps:bps,resumes:resumes,fin:fin,idle:T-lastEnd};
}
// each status its own colour (Ayan 30 Nov 01:20); used for the badge and the border of the status row
var CHIPC={'STARTED':'#4f46e5','SETTING UP':'#0d9488','STARTING':'#0284c7','WAITING':'#d97706','PAUSED':'#dc2626','RESUMING':'#0891b2',
  'AGENT WORKING':'#db2777','AGENT ANSWERED':'#16a34a','NEEDS YOU':'#dc2626','TURN FAILED':'#b91c1c','WORKING':'#2563eb','FINISHING':'#65a30d','FINISHED':'#16a34a','STOPPED':'#475569','ENDED':'#c2410c','READY':'#2563eb',
  'BUILDING':'#0284c7','LAUNCHING':'#0284c7','INDEXING':'#0284c7'};
// The conversation (1 Dec 2026, Ayan; added in Agent Debug Recorder for IntelliJ, report/ORIGIN.md): the recorder writes
// your prompts and the agent's answers as steps marked "Message: from you, ..." or "Message: from agent (Claude), ..."
// (reports before v0.3-34: "from Claude, ..."). While live,
// the newest message since the agent's last call says who has to act: the agent's answer or question means it waits for
// you (AGENT (CLAUDE) ANSWERED, YOUR TURN before v0.3-36), a permission request NEEDS YOU, your message means the agent works on it. Debugger events after a
// message (the pause your request caused) do not change that. IDLE_UNKNOWN: how long without any event before
// "No agent activity" (an Esc interrupt sends nothing).
var IDLE_UNKNOWN=120000;
function msgOf(s){var m=s&&s.args&&s.args.Message;if(!m)return null;var c=/^from (agent \(|Claude, )/.test(m);
  return {claude:c,you:!c,kind:m.replace(/^from (agent \([^)]*\)|Claude|you), /,''),permission:/permission/.test(m),interim:/background task is still running/.test(m),failed:/failed/.test(m),prompt:/your prompt/.test(m)};}
// The page never names the agent bare (Ayan, 2 Dec 2026): "agent (Claude)", so another agent reads "agent (its name)".
// The name comes from the recording: its messages ("Message: from agent (Claude), ..."), else the agent's client.
function agShort(){if(agShort.v!==undefined)return agShort.v;var n='';
  (D.steps||[]).some(function(s){var m=s.args&&s.args.Message&&/^from agent \(([^)]+)\)/.exec(s.args.Message);if(m)n=m[1];return !!m;});
  if(!n){var c=String(D.agent&&D.agent.client||'');n=/^claude/i.test(c)?'Claude':c?agentName().name:'';}
  if(n)agShort.v=n;return n;}
function agT(){var n=agShort();return n?'agent ('+n+')':'agent';}
function AgT(){var n=agShort();return n?'Agent ('+n+')':'Agent';}
// The newest message blinks only while it is the newest entry, and for 2 minutes at most (Ayan, 1 Dec 22:54): after
// that the status stays, without blinking (still: no blinking dot).
var GLOW_MS=120000;
function fresh(st,i){return i===st.seen.length-1&&st.idle<GLOW_MS;}
// IntelliJ's launch pipeline (Agent Debug Recorder for IntelliJ v0.3-31, Ayan 2 Dec 09:51; report/ORIGIN.md): the
// recorder writes IntelliJ's own launch, build and indexing as steps that open when they start and close when they end
// ("IntelliJ launch: App (Debug)", "Build before launch: App", "Project build ...", "Indexing ..."). While one is open,
// or the agent's launch call waits, the status line says what each side is doing and for how long. The clocks are the
// page's own (it redraws every second); no progress is made up: IntelliJ reports none for a build here.
// The agent's shell tool (Claude Code's Bash) (Agent Debug Recorder for IntelliJ v0.3-33, Ayan 2 Dec 13:10): its calls are steps
// titled "Shell: <command>"; they are not MCP messages, so they are not in the call log or the diagram's message flow.
// REC-114 (Ayan, 5 Dec 2026): PowerShell and Monitor commands too ("PowerShell: ...", "Monitor: ..."), and the agent's
// other own tools (Read, Grep, Glob, LSP; the names Claude Code gives them, as in HookConfig.AGENT_TOOLS): its own work
// outside the debugger, never an MCP message.
var OWN_TOOLS=/^(Bash|PowerShell|Monitor|Read|Grep|Glob|LSP|Edit|Write|MultiEdit|NotebookEdit|Skill)$/;   // REC-179: Skill
function isShell(s){return /^(Shell|PowerShell|Monitor)(: | command$)/.test(s.title);}
function isLocal(s){return !!s&&(isShell(s)||OWN_TOOLS.test(s.tool||''));}
// REC-115 (Ayan, 5 Dec 2026): who did what, for IntelliJ recordings. A kind per step, shown as a coloured left bar and a
// label (colour is never the only cue), and a title that names its source. Breakpoints in IntelliJ's red (Ayan, option A):
// set, logpoint (doesn't pause; dashed), removed (pale). Only what was recorded. ActivityKinds.java does the same for the
// Runtime sequence list; keep both alike.
// REC-111: the agent's editing tools (Claude Code's and IntelliJ MCP's), as ActivityKinds.EDITING
var AK_EDIT=/^(Edit|Write|MultiEdit|NotebookEdit|replace_text_in_file|create_new_file|apply_patch|rename_refactoring|reformat_file)$/;
var AK_READ=/^(Read|Grep|Glob|LSP|read_file|search_text|search_file|search_in_files_by_text|find_files_by_name_keyword|get_file_text_by_path|list_directory_tree|get_file_problems)$/;
// REC-241: the run configuration the agent writes for itself, and deletes again, is a tool of its debugging, not a change to the code
var AK_OWN_RUN=/(^|[\s\\\/])agent-debug-tests\.run\.xml$/;
function akind(s){if(!isIJ()||!s||msgOf(s))return '';var t=s.title||'',tool=s.tool||'',src=String(s.args&&s.args.Source||'');
  if(/^When the agent/.test(t))return '';
  if(s.kind==='STOP'&&s.cls)return 'ps';
  if(/breakpoint/.test(tool)){if(/remove/.test(tool))return 'bpx';if(/list/.test(tool))return 'dbg';
    var mx=bpMix(s);if(mx)return mx.lp&&!mx.bp?'lp':'bp';
    return (s.reader||[]).some(function(l){return /^\s*(suspendPolicy: NONE|logExpression: )/.test(l);})?'lp':'bp';}
  if(s.kind==='BREAKPOINT'&&/^Breakpoint /.test(t))return /^Breakpoint removed/.test(t)?'bpx':/\(doesn't pause\)/.test(t)?'lp':'bp';
  if(AK_OWN_RUN.test(String((s.args&&s.args.Changed)||t).trim())&&(AK_EDIT.test(tool)||(s.args&&s.args.Changed)))return isShell(s)?'cmd':'dbg';
  if(AK_EDIT.test(tool)||(s.args&&s.args.Changed))return 'ed';
  if(isShell(s))return 'cmd';
  if(AK_READ.test(tool))return 'rd';
  if(/observed by/.test(src))return 'ob';
  return tool?'dbg':'';}
// REC-209 (Ayan, 10 Dec 10:26): a call that set several at once ("Set 3 breakpoints", 2026.3's xdebug_set_breakpoints)
// counts as logpoints from what IntelliJ itself reported for each place ("Breakpoint added/changed: X (doesn't pause)",
// the last report per place wins); the agent's arguments are cut in the report and can't be read. Null: nothing seen.
function bpMix(s){var last={},n=0;(s.reader||[]).forEach(function(l){var m=/^\s*Breakpoint (added|changed): (\S+:\d+)(.*)$/.exec(l);
    if(m){if(last[m[2]]===undefined)n++;last[m[2]]=/\(doesn't pause\)/.test(m[3]);}});
  if(!n)return null;var lp=0;Object.keys(last).forEach(function(k){if(last[k])lp++;});return {bp:n-lp,lp:lp};}
// REC-209: a call that removed only logpoints (each "Breakpoint removed: X (doesn't pause)")
function lpRemovedOnly(s){var r=(s.reader||[]).filter(function(l){return /^\s*Breakpoint removed: /.test(l);});
  return r.length>0&&r.every(function(l){return /\(doesn't pause\)/.test(l);});}
function akLabel(k,s){return {dbg:/^xdebug_/.test(s.tool||'')?'debugger':'IntelliJ tool',bp:'\u25CF breakpoint',lp:'\u25CB logpoint',bpx:'\u25CF removed',ps:'pause',cmd:'command',rd:'code',ob:'IntelliJ',ed:'code change'}[k]||'';}
// REC-121 Fix and verify (Ayan, 5 Dec 19:11-21:18; reviewed with ChatGPT's review of 5 Dec): for IntelliJ recordings,
// an answer written to the debugging skill's headings shows under three questions, Understand, Fix, Verify:
// "Why did the problem happen?" (was "the bug"; Ayan 7 Dec 18:49: it may be a bug or another issue), "What should I change?", "How can I check that the change works?". Each block says where it
// comes from: OBSERVED (recorded by the plugin) or AGENT (the agent's own words). The report never says what it can't
// know: no "not applied", "not tested", no outcome that wasn't recorded. A part the agent left out says so; nothing is
// filled in. No "Root cause" and "Fix" heading, a duplicate heading, or another recording mode: the Conclusion as before.
// The agent's full answer stays below, folded. Live view only: File.java:line opens in IntelliJ ("openSource") and Copy
// goes through IntelliJ ("copyText"); #step jumps to the Timeline in both.
var FV_HEADS=[['cause',/^root cause/i],['happened',/^what happened/i],['fix',/^(recommended |suggested |proposed )?fix\b/i],['test',/^(suggested )?(regression )?test\b/i],
  ['check',/^(how to (check|verify)|verif)/i],['evidence',/^evidence/i]];
function fvParts(t){var p={lead:''},cur='lead',fence=false,bad=false;String(t||'').split('\n').forEach(function(l){
    if(/^\s*(```|~~~)/.test(l)){fence=!fence;if(cur)p[cur]+=l+'\n';return;}
    var h=fence?null:l.match(/^#{1,3}\s+(.+?)\s*#*\s*$/);
    if(h){cur=null;FV_HEADS.some(function(x){if(!x[1].test(h[1]))return false;if(p[x[0]]!=null)bad=true;else{cur=x[0];p[cur]='';}return true;});return;}
    if(cur)p[cur]+=l+'\n';});
  return !bad&&p.cause!=null&&p.fix!=null?p:null;}
var FV_REF=/(^|[^\w$])((?:[\w.-]+\/)*[A-Za-z_][\w$]*\.(?:java|kt)):(\d{1,6})\b/g;
// REC-300 (Ayan, 29 Dec 2026 15:28-15:36): a place recorded before the agent changed the file has another line number now.
// The recorded edits hold the file before and after, so the new number is worked out here, without the agent and without
// tokens. The Conclusion shows it beside the old number; a click opens the new line. Only for a place that is certainly
// of the old file (lnMeans); in doubt, or when an edit could not be read, nothing is added and the link is as before.
var LN={d:null,k:'',F:{},M:{},on:null};
function lnMemo(){var st=window.__st;if(!st||!D||!isIJ())return null;var k=st.seen.length+'|'+st.seen.filter(function(s){return st.done(s);}).length;
  if(LN.d!==D||LN.k!==k){LN.d=D;LN.k=k;LN.F={};LN.M={};}return st;}
function lnFile(file){var st=lnMemo();if(!st)return null;if(file in LN.F)return LN.F[file];
  var E=edEntries(st.seen).filter(function(e){return String(e.file).split(/[\\\/]/).pop()===file;}),S=E.map(function(e){return D.steps[e.n-1];}),p={};
  S.forEach(function(s){p[String(edArg(s,'file_path')||'?').replace(/\\/g,'/').toLowerCase()]=1;});
  var net=E.length&&Object.keys(p).length===1&&E.every(function(e){return /^(Edit|MultiEdit|Write)$/.test(e.tool);})?cvNet(S):null;
  return LN.F[file]=net&&!net.isNew?{E:E,S:S,before:net.before,after:net.after}:null;}
// The line of the file as it was before step n (0: before the first change): {to, text, gone}; null: not known, or no change since.
function lnMap(file,line,n){try{var F=lnFile(file);if(!F)return null;var c=F.E.filter(function(e){return n&&e.n<n;}).length;if(c===F.E.length)return null;
    var mk=file+'|'+c,m=LN.M[mk];if(m===undefined){var x=c?cvNet(F.S.slice(0,c)):{after:F.before},a=x&&x.after,T=function(l){return l.trim();},ops=a&&cvDiff(a.map(T),F.after.map(T));m=null;
      if(ops){m={a:a,to:[],gone:[]};var i=0,j=0,cnt=function(L,t){return L.filter(function(l){return l.trim()===t;}).length;};
        ops.forEach(function(o){if(o[0]==='+'){j++;return;}i++;if(o[0]==='='){m.to[i]=++j;return;}
          var t=o[1];if(t.length>7&&cnt(a,t)===1&&cnt(F.after,t)===1)m.to[i]=F.after.findIndex(function(l){return l.trim()===t;})+1;   // moved to another place
          else{m.to[i]=Math.min(j+1,F.after.length);m.gone[i]=true;}});}
      LN.M[mk]=m;}
    line=+line;return m&&m.to[line]?{to:m.to[line],text:m.a[line-1].trim(),gone:!!m.gone[line]}:null;}catch(z){return null;}}
// Is the number the agent wrote one of the file before its change? Yes when it is the place under "Where it starts" shown
// from the old file, or was recorded before the change (a pause, a breakpoint, a logpoint), or the words written with it
// are on the old line and not on the new one. Never when those words are only on the new line.
function lnMeans(file,line){var C=LN.on,F=C&&lnFile(file);if(!F)return false;var was=F.before[line-1],now=F.after[line-1];if(was==null||!was.trim())return false;
  if(C.where===file+':'+line)return true;if(pvPrefersNew(C.t,file,line,was,now))return false;
  if(now==null||now.trim()!==was.trim()&&pvPrefersNew(C.t,file,line,now,was))return true;
  if(!F.seen){F.seen={};D.steps.forEach(function(s){if(s.n>=F.E[0].n)return;if(s.kind==='STOP'&&s.cls)F.seen[String(s.cls).split('.').pop().split('$')[0]+'.'+file.split('.').pop()+':'+s.line]=1;
      if(!/breakpoint|logpoint/i.test(s.title||''))return;(String(s.title).match(/[\w$]+\.(?:java|kt):\d+/g)||[]).forEach(function(x){F.seen[x]=1;});});}
  return !!F.seen[file+':'+line];}
function lnText(x,full){return x.gone?'changed by the '+agT():'line '+x.to+(full?' after the change by the '+agT():' after the change');}
function lnMark(file,line,full,sure){if(!LN.on||!sure&&!lnMeans(file,+line))return '';var x=lnMap(file,line,0);if(!x||!x.gone&&x.to===+line)return '';
  return ' <span class="lnnow" title="'+esc(file)+':'+(+line)+' is the line before the change by the '+esc(agT())+'">&#8594; '+esc(lnText(x,full))+'</span>';}
function lnRow(file,line){var x=lnMark(file,line)&&lnMap(file,line,0);return !x?'':'<div class="lnrow"><span class="ln"></span><b>&#8627; '+(x.gone?'this line was changed by the '+esc(agT()):'now line '+x.to+': moved by the change of the '+esc(agT()))+'</b></div>';}
function lnTip(file,line,n,tip){var x=lnMap(file,line,n);return x&&(x.gone||x.to!==+line)?tip+': '+lnText(x,true):tip;}
// What a click sends: the number, and where the file changed since, the new number with the line's text, so that IntelliJ
// can find the line itself, also when the change was taken back later ("64|repository.save(order);").
function lnArg(file,line,n){var x=lnMap(file,line,n);return x?x.to+'|'+x.text:String(line);}
function lnOpen(e,name,file,line,n){if(e){e.preventDefault();e.stopPropagation();}return adCall(name,file,lnArg(name==='open'?lnClass(file):String(file).split('/').pop(),line,n));}
function lnStep(html,n){if(!(M&&M.live))return html;return html.replace(FV_REF,function(m,b,f,l){var file=f.split('/').pop();
  return b+'<a href="#" class="srcl" title="'+esc(lnTip(file,l,n,'Open in IntelliJ IDEA'))+'" onclick="return lnOpen(event,\'openSource\',\''+f+'\','+l+','+n+')">'+f+':'+l+'</a>';});}
function lnClass(c){var b=String(c).split('.').pop().split('$')[0];return lnFile(b+'.kt')?b+'.kt':b+'.java';}
// marks: 'full' or 'short' puts the new number beside the place, else only the click and its hint know it (the agent's
// running text stays as it wrote it)
function fvLinks(html,marks){var live=M&&M.live,pre=0,had={},first=marks==='full';if(!live&&!LN.on)return html;
  html=html.replace(/(<[^>]*>)|([^<]+)/g,function(all,tag,text){if(tag){if(/^<pre\b/i.test(tag))pre++;else if(/^<\/pre/i.test(tag))pre--;return tag;}
    return text.replace(FV_REF,function(m,b,f,n,at){var file=f.split('/').pop(),k=file+':'+n,old=LN.on&&lnMeans(file,+n),range=/^\s*[-\u2013]\s*\d/.test(text.slice(at+m.length)),
        mark=marks&&!pre&&!range&&!had[k]&&old?lnMark(file,n,first):'';if(mark){had[k]=mark;first=false;}
      return b+(live?'<a href="#" class="srcl" title="'+(old?esc(lnTip(file,n,0,'Open in IntelliJ IDEA')):'Open in IntelliJ IDEA (the file as it is now)')+'" onclick="return '+(old?'lnOpen(event,\'openSource\',\''+f+'\','+n+',0)':'adCall(\'openSource\',\''+f+'\',\''+n+'\')')+'">'+f+':'+n+'</a>':f+':'+n)+(mark?'\u0002'+k+'\u0002':'');});});
  // the mark stands after the code the place is written in, not inside it
  for(var i=0;i<20&&/\u0002[^\u0002<]+\u0002[^<\u0002]*<\/code>/.test(html);i++)html=html.replace(/(\u0002[^\u0002<]+\u0002)([^<\u0002]*<\/code>)/g,'$2$1');
  return html.replace(/\u0002([^\u0002]+)\u0002/g,function(_,k){return had[k]||'';});}
function fvGo(n){if(typeof avOn!=='undefined'&&avOn)avSet(null,'tl');
  if(typeof tlfActive==='function'&&tlfActive())tlfClear();   // REC-198: a filtered list may not hold the step
  setTimeout(function(){var td=function(k){return [].slice.call(document.querySelectorAll('td.n')).filter(function(t){return t.textContent===String(k);})[0];},c=td(n);
    // REC-196: a read or check shown in its pause's box: go to that pause
    if(!c&&D&&D.steps)for(var k=n-2;k>=0;k--){var s=D.steps[k];if(s.kind==='STOP'||s.kind==='STEP'||s.kind==='LAUNCH'){if(s.kind==='STOP'&&s.cls)c=td(s.n);break;}}
    if(c){var tr=c.parentNode;tr.scrollIntoView({block:'center',behavior:'smooth'});tr.classList.add('fvflash');setTimeout(function(){tr.classList.remove('fvflash');},1600);}
    else adToast('Step #'+n+' is in a folded group of the Timeline');},80);return false;}
var CV_OV=false;   // drawing the Overview: links say "Timeline ›", the step numbers in the tooltip (Ayan, 7 Dec 23:02)
function fvStepLink(n){return CV_OV?'<a href="#" class="fvstep cvtl" title="Step '+n+' in the Timeline" onclick="return fvGo('+n+')">Timeline &#8250;</a>'
  :'<a href="#" class="fvstep" title="Open step '+n+' in the Timeline" onclick="return fvGo('+n+')">step '+n+' &#8250;</a>';}
// several steps as one label: "steps 58, 60 ›", a long run "steps 61–76 ›" (each number opens its step in the Timeline)
function fvStepNum(n){return '<a href="#" class="fvstep" title="Open step '+n+' in the Timeline" onclick="return fvGo('+n+')">'+n+'</a>';}
function fvSteps(ns){ns=ns.filter(function(n,i){return ns.indexOf(n)===i;});if(!ns.length)return '';if(ns.length===1)return fvStepLink(ns[0]);
  if(CV_OV)return '<a href="#" class="fvstep cvtl" title="Steps '+ns.join(', ')+' in the Timeline (opens the first)" onclick="return fvGo('+ns[0]+')">Timeline &#8250;</a>';
  return '<span class="fvsteps">steps '+(ns.length>5?fvStepNum(ns[0])+'&#8211;'+fvStepNum(ns[ns.length-1]):ns.map(fvStepNum).join(', '))+' &#8250;</span>';}
function fvCopy(id){var e=document.getElementById(id),t=e?e.textContent:'';if(!t)return false;
  if(M&&M.live&&typeof window.adAction==='function')return adCall('copyText',t);
  try{var x=document.createElement('textarea');x.value=t;document.body.appendChild(x);x.select();document.execCommand('copy');x.remove();adToast('Copied');}catch(z){adToast('Select the text and copy it');}
  return false;}
// An argument as recorded: a multi-line one (a PowerShell script, a here-doc) goes on until the next argument or section.
function fvArg(s,name){var r=s.reader||[],re=new RegExp('^\\s+'+name+': ([\\s\\S]*)$');
  for(var i=0;i<r.length;i++){var m=r[i].match(re);if(!m)continue;var v=[m[1]];
    for(var j=i+1;j<r.length&&!/^  [A-Za-z_][\w-]*:(\s|$)/.test(r[j])&&!/^[A-Z][\w ]*:(\s|$)/.test(r[j]);j++)v.push(r[j]);   // "Result:", "Result: text", "Error: …" end it
    return v.join('\n');}
  return '';}
function fvOut(s){var r=s.reader||[],i=r.findIndex(function(l){return /^\s+stdout:/.test(l);});if(i<0)return '';
  var first=r[i].replace(/^\s+stdout:\s?/,'');if(first.trim())return first.trim();
  for(var j=i+1;j<r.length&&/^\s{3,}/.test(r[j]);j++)if(r[j].trim())return r[j].trim();return '';}
// The requests a recorded command makes, read from the command itself (nothing is run): method, full URL, the data sent.
// Words are split as the shell would (quotes kept together); ; && || | ( ) and new lines end a command; NAME=value set
// earlier in the same command fills in $NAME and ${NAME}. Headers are never shown (they can carry tokens: REC-122).
function fvWords(cmd){var segs=[],w=[],cur=null,q=null,i,c;
  function word(){if(cur!==null){w.push(cur);cur=null;}}function seg(){word();if(w.length)segs.push(w);w=[];}
  for(i=0;i<cmd.length;i++){c=cmd[i];
    if(q){if(c===q){q=null;}else if(c==='\\'&&q==='"'&&i+1<cmd.length&&/["\\$`]/.test(cmd[i+1])){cur+=cmd[++i];}else cur+=c;continue;}
    if(c==="'"||c==='"'){q=c;if(cur===null)cur='';continue;}
    if(c==='\\'&&i+1<cmd.length){cur=(cur||'')+cmd[++i];continue;}
    if(/[;&|()\n]/.test(c)){seg();continue;}
    if(/\s/.test(c)){word();continue;}
    cur=(cur||'')+c;}
  seg();return segs;}
var FV_METHODS=/^(GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS)$/i;
function fvReqs(cmd){var vars={},used={},R=[],partial=false,cut=FV_CUT.test(cmd),loop=/(^|[\s;&|(])(for|while|until)\s[\s\S]*;\s*do\b/.test(cmd)||/(^|[\s;{}])(while|for|foreach)\s*\(|(^|[\s;}])do\s*\{/i.test(cmd);   // shell, PowerShell
  var sub=function(x,peek){return String(x).replace(/\$\{?([A-Za-z_]\w*)\}?/g,function(m,n){if(vars[n]==null)return m;if(!peek)used[n]=vars[n];return vars[n];});},
    segs=fvWords(cut?cmd.replace(FV_CUT,''):cmd);   // a cut command: only its last part can be incomplete
  segs.forEach(function(ws,si){
    var a=ws[0]&&ws[0].match(/^([A-Za-z_]\w*)=(.*)$/);if(a&&ws.length===1){vars[a[1]]=sub(a[2]);return;}
    var k=-1,kind='';ws.some(function(x,j){var b=x.replace(/^\$?[A-Za-z_]\w*=/,'').replace(/^.*[\/\\]/,'').toLowerCase();
      if(b==='curl'||b==='curl.exe'){k=j;kind='curl';return true;}
      if(/^(invoke-restmethod|invoke-webrequest|irm|iwr)$/.test(b)){k=j;kind='ps';return true;}
      if(b==='wget'||b==='wget.exe'){k=j;kind='wget';return true;}return false;});
    if(k<0)return;
    var m='',url='',body=[],file='',json=false,get=false,j,x,nx;
    for(j=k+1;j<ws.length;j++){x=ws[j];nx=ws[j+1];
      if(kind==='curl'){
        if(x==='-X'||x==='--request'){m=nx||'';j++;}else if(/^-X[A-Z]+$/.test(x))m=x.slice(2);
        else if(/^(-d|--data|--data-raw|--data-binary|--data-ascii|--data-urlencode|--json)$/.test(x)){if(x==='--json')json=true;if(nx!=null){if(/^@/.test(nx)&&x!=='--data-raw')file=nx.slice(1);else body.push(nx);}j++;}
        else if(x==='-G'||x==='--get')get=true;
        else if(/^(-H|--header|-o|--output|-w|--write-out|-u|--user|-m|--max-time|--connect-timeout|-b|--cookie|-A|--user-agent|-e|--referer|-F|--form|--retry|-x|--proxy)$/.test(x))j++;
        else if(x==='--url'){url=nx||'';j++;}
        else if(!url&&/^https?:\/\//i.test(sub(x,1)))url=x;}
      else if(kind==='ps'){var o=x.toLowerCase();
        if(o==='-method'){m=nx||'';j++;}else if(o==='-uri'){url=nx||'';j++;}else if(o==='-body'){if(nx!=null)body.push(nx);j++;}
        else if(o==='-infile'){file=nx||'';j++;}else if(/^-/.test(x)&&nx!=null&&!/^-/.test(nx)&&!/^https?:\/\//i.test(sub(nx,1)))j++;
        else if(!url&&/^https?:\/\//i.test(sub(x,1)))url=x;}
      else{if(/^--method=/.test(x))m=x.slice(9);else if(/^--post-data=/.test(x))body.push(x.slice(12));else if(/^--post-file=/.test(x))file=x.slice(12);
        else if(!url&&/^https?:\/\//i.test(sub(x,1)))url=x;}}
    if(!url)return;url=sub(url);
    if(!/^https?:\/\/[^\/\s?#]+/i.test(url)){if(cut&&si===segs.length-1)partial=true;return;}   // the address itself was cut off
    var bd=body.length?sub(body.join('&')):'';
    m=(m||(get?'GET':bd||file||json?'POST':'GET')).toUpperCase();if(!FV_METHODS.test(m))m=m.slice(0,10);
    R.push({method:m,url:url,body:bd,file:file,cut:cut&&si===segs.length-1});});
  return {reqs:R,vars:used,loop:loop&&R.length>0,partial:partial};}
function fvPath(u){return String(u).replace(/^https?:\/\/[^\/?#]+/i,'').replace(/#.*$/,'')||'/';}
// A request run in the background has no answer in its own step. When the agent later read that task's output (the same
// task id), that is its answer: the status and the first line, with the step that read it.
function fvBgAnswer(st,s){var id=fvArg(s,'backgroundTaskId').trim(),i,L=st.seen;if(!id)return null;
  for(i=L.indexOf(s)+1;i<L.length;i++){var r=L[i],all=(r.reader||[]).join('\n');if(r===s||all.indexOf(id)<0||!st.done(r)||r.status==='FAILED')continue;
    var text='';
    if(r.tool==='Read'){var c=all.match(/"content":"((?:\\.|[^"\\])*)/);if(!c)continue;try{text=JSON.parse('"'+c[1]+'"');}catch(z){text=c[1].replace(/\\n/g,'\n').replace(/\\"/g,'"');}}
    else if(/^(BashOutput|TaskOutput)$/.test(r.tool||'')){var k=(r.reader||[]).findIndex(function(l){return /^\s+(stdout|output):/.test(l);});if(k<0)continue;
      text=(r.reader||[]).slice(k).map(function(l){return l.replace(/^\s+(stdout|output):\s?/,'').trim();}).join('\n');}
    else continue;
    text=text.replace(FV_CUT,'\u2026');
    var code0=(text.match(/^\s*HTTP\/[\d.]+ (\d{3})/)||[])[1];
    if(code0){var b=text.search(/\r?\n\s*\r?\n/);text='HTTP '+code0+'\n'+(b<0?'':text.slice(b));}   // curl -i: the status line, then the body after the headers
    var lines=text.split('\n').map(function(l){return l.trim();}).filter(function(l){return l&&!/^\[exited with code/.test(l);}),
      code=(text.match(/HTTP[ \/]?(?:1\.1 )?(\d{3})/)||[])[1],first=lines.filter(function(l){return !/^(\w+ )?HTTP \d{3}$/.test(l);})[0]||'';
    return {n:r.n,out:code==='000'?'no response (HTTP 000)':code?'HTTP '+code:'finished',first:first.length>160?first.slice(0,160)+'\u2026':first};}
  return null;}
function fvReqHtml(q,note){var b=q.body?(q.body.length>300?q.body.slice(0,300)+'\u2026':q.body):'';
  return '<div class="fvreq"><span class="fvm fvm'+esc(q.method)+'">'+esc(q.method)+'</span> <code>'+esc(q.url)+'</code>'+(note?' <span class="note">&#183; '+note+'</span>':'')
    +(q.cut?' <span class="fvcut">incomplete in the recording</span>':'')+'</div>'
    +(b?'<div class="fvbody"><span class="fvbl">body</span> <code>'+esc(b)+'</code></div>':q.file?'<div class="fvbody"><span class="fvbl">body</span> <span class="note">from '+esc(q.file)+' (its contents are not in the recording)</span></div>':'');}
function fvVarsNote(v){var k=Object.keys(v||{});return k.length?'<div class="note">'+k.map(function(n){return '$'+esc(n)+' is '+esc(v[n]);}).join(', ')+', set earlier in the same command</div>':'';}
// "How to check": each request the agent names (METHOD /path or METHOD http://...), matched to the recorded requests by
// method and path: the full URL, the data sent, whether the agent's own data is the same, and the result each time.
function fvNamed(t){var N=[],seen={},lines=String(t||'').split('\n'),fence=false;
  lines.forEach(function(l,i){if(/^\s*(```|~~~)/.test(l)){fence=!fence;return;}
    var re=/\b(GET|POST|PUT|PATCH|DELETE|HEAD)\s+`?((?:https?:\/\/[^\s`'"<>)]+)|\/[^\s`'"<>),]*)/g,m;
    while((m=re.exec(l))){var path=fvPath(m[2].replace(/[.:;]+$/,'')),key=m[1]+' '+path;if(seen[key])continue;seen[key]=1;
      var body='';if(fence){for(var j=i+1;j<lines.length&&!/^\s*(```|~~~)/.test(lines[j]);j++){if(!lines[j].trim())break;if(/^\s*[\[{]/.test(lines[j])||body){body+=(body?'\n':'')+lines[j];}else break;}}
      N.push({method:m[1],path:path,body:body.trim()});}});
  return N;}
function fvSameBody(a,b){var n=function(x){try{return JSON.stringify(JSON.parse(x));}catch(z){return String(x).replace(/\s+/g,'');}};return n(a)===n(b);}
function fvChecked(t,R){var N=fvNamed(t);if(!N.length)return '';var A=agT();
  var items=N.map(function(q){var hits=[];R.forEach(function(r){(r.reqs||[]).forEach(function(x){if(x.method===q.method&&fvPath(x.url)===q.path)hits.push({r:r,x:x});});});
    if(!hits.length)return '<li><div class="fvreq"><span class="fvm fvm'+q.method+'">'+q.method+'</span> <code>'+esc(q.path)+'</code></div><div class="fvmiss">Not in the recording.</div></li>';
    var x=hits[0].x,o='<li>'+fvReqHtml({method:x.method,url:x.url,body:x.body,file:x.file,cut:x.cut}),sent=hits.filter(function(h){return h.x.body;})[0];
    if(q.body&&sent)o+='<div class="'+(fvSameBody(q.body,sent.x.body)?'fvsamedata">&#10003; same data as the request in the recording':'fvdiffer">The '+esc(A)+'&#39;s data differs from the request in the recording (shown above)')+'</div>';
    hits.forEach(function(h,j){var r=h.r,one=(r.reqs||[]).length===1;
      var when=hits.length<2?'recorded':(['first','second','third','fourth','fifth'][j]||'time '+(j+1))+' time';
      o+='<div class="fvout">'+when+': '
        +(one?esc(r.out)+(r.first?' &#183; <span class="fvfirst">'+esc(r.first)+'</span>':''):'one of '+r.reqs.length+' requests in one command; its output is at')+' '+fvStepLink(r.n)
        +(one&&r.bgn?' <span class="note">&#183; from the background output the '+esc(A)+' read, </span>'+fvStepLink(r.bgn):'')+'</div>';});
    return o+'</li>';});
  return '<div class="fvsub"><h4>The requests named above, as recorded <span class="tag obs">OBSERVED</span></h4><div class="note">Full address and data from the commands the '+esc(A)+' ran, and the result each got in this recording.</div><ol class="fvchk">'+items.join('')+'</ol></div>';}
// The line of code at each File.java:line the agent names (analysis.refs, read when it answered): shown under a
// heading or a line of its own that names it, the first time, in "How the agent knows".
function fvRefKey(f,n){return String(f).split('/').pop()+':'+n;}
function fvWithLines(md0,refs){if(!refs)return md0;var seen={},fence=false,held=[],out=[];
  var box=function(a){return '\n```java\n'+a.join('\n')+'\n```\n';},
    found=function(l){var add=[];l.replace(new RegExp(FV_REF.source,'g'),function(m,pre,f,n){var k=fvRefKey(f,n);if(refs[k]!=null&&!seen[k]){seen[k]=1;add.push({k:f.split('/').pop()+':'+n,t:String(refs[k]).trim()});}return m;});return add;};
  String(md0||'').split('\n').forEach(function(l){
    var row=!fence&&/^\s*\|/.test(l);
    // a remark in running text ("I started it from Main.java:23") needs no line of code under it
    if(!fence&&!row&&!held.length&&l.trim()&&!/^\s*([-*+]|\d+[.)])\s/.test(l)&&!/^.{0,60}?[\w$]\.(java|kt):\d/.test(l)&&!/^\s*(```|~~~)/.test(l)){out.push(l);return;}
    if(!row&&held.length){out.push(box(held.map(function(a){return a.k+'  '+a.t;})));held=[];}   // after a table: one box, each line with its place
    if(/^\s*(```|~~~)/.test(l)){fence=!fence;out.push(l);return;}
    if(row){held=held.concat(found(l));out.push(l);return;}
    if(fence||/^\s*([-*+]|\d+\.)\s/.test(l)||/^\s{2,}/.test(l)){out.push(l);return;}
    var add=found(l);out.push(add.length?l+'\n'+box(add.map(function(a){return a.t;})):l);});
  if(held.length)out.push(box(held.map(function(a){return a.k+'  '+a.t;})));
  return out.join('\n');}
// The fix's Before and After blocks: tinted red and green, the lines that differ marked - and + (a line-by-line
// comparison of the two blocks); a ```diff block is coloured by its own - and +.
function fvLcs(a,b){var n=a.length,m=b.length,T=[],i,j;for(i=0;i<=n;i++){T.push(new Array(m+1).fill(0));}
  for(i=n-1;i>=0;i--)for(j=m-1;j>=0;j--)T[i][j]=a[i].trim()===b[j].trim()?T[i+1][j+1]+1:Math.max(T[i+1][j],T[i][j+1]);
  var inA={},inB={};i=0;j=0;while(i<n&&j<m){if(a[i].trim()===b[j].trim()){inA[i]=1;inB[j]=1;i++;j++;}else if(T[i+1][j]>=T[i][j+1])i++;else j++;}return [inA,inB];}
function fvCodeLines(lines,keep,mark,cls){return '<pre class="fvdiff '+cls+'">'+lines.map(function(l,i){var same=keep[i]||!l.trim()||/^\s*(\.\.\.|\u2026)\s*$/.test(l);
    return '<span class="'+(same?'fvsame':'fv'+cls)+'"><span class="fvmk">'+(same?' ':mark)+'</span>'+(esc(l)||' ')+'</span>';}).join('')+'</pre>';}
// REC-230 (0.5.13; Ayan, 21 Dec 18:58): when the agent changed the code itself (a recorded edit of a file that is not a
// test), the change is shown from the recording below ("Code changed during this investigation", − and +). The agent's
// own before/after blocks are then folded: written from memory, they can hold "// ..." and lines that describe code
// instead of showing it. Without a recorded change (a fix only suggested), its blocks show as before.
function fvFixApplied(t,st){
  var code=(edEntries(st.seen)||[]).some(function(e){return !/[\\\/]src[\\\/]test[\\\/]|(Test|Tests|IT)\.(java|kt)$/.test(String(e.file||''));});
  if(!code)return fvFix(t);
  var blocks=[],prose=String(t||'').replace(/^[ \t]*(```|~~~)[^\n]*\n[\s\S]*?^[ \t]*\1[ \t]*$\n?/gm,function(b){blocks.push(b);return '';});
  if(!blocks.length)return fvFix(t);
  // labels that only introduced a block ("Before:", "**After the fix:**") go with it
  prose=prose.split('\n').filter(function(l){return !/^\s*(\*\*|__)?(before|after)(\s+the\s+(fix|change))?\s*:?\s*(\*\*|__)?\s*$/i.test(l);}).join('\n');
  return fvFix(prose.replace(/\n{3,}/g,'\n\n'))+'<details class="fvagcode" data-k="fvagcode"><summary>The '+esc(agT())+'\'s own before and after, as it wrote it · the recorded change is under “Code changed during this investigation”</summary>'+fvFix(blocks.join('\n'))+'</details>';}
// REC-263: three labelled lines the skill asks for with each change ("**Before**: … **Now**: … **Should be**: …"), side by
// side. Without both Before and Now the text stays as it is. {text, sets: [[label, text]…]}
var BN_LINE=/^\s*(?:[-*+]\s+)?(?:\*\*|__)?\s*(before|now|should be|required)\s*:?\s*(?:\*\*|__)?\s*:?\s+(\S.*)$/i;
function fvSets(t){var L=String(t||'').split('\n'),out=[],sets=[],i=0,fence=false;
  while(i<L.length){if(/^\s*(```|~~~)/.test(L[i]))fence=!fence;var m=!fence&&BN_LINE.exec(L[i]);if(!m||!/^before$/i.test(m[1])){out.push(L[i++]);continue;}
    var S=[],j=i,used=i;while(j<L.length){var x=BN_LINE.exec(L[j]);if(x&&!S.some(function(s){return s[0].toLowerCase()===x[1].toLowerCase();})){S.push([x[1],x[2]]);used=++j;}
        else if(!L[j].trim())j++;else if(S.length&&/^\s{2,}\S/.test(L[j])&&!/^\s*[-*+]\s/.test(L[j])){S[S.length-1][1]+=' '+L[j].trim();used=++j;}else break;}
    if(S.length<2||!S.some(function(s){return /^now$/i.test(s[0]);})){out.push(L[i++]);continue;}
    out.push('','BNSET'+sets.length+'X','');sets.push(S);i=used;}
  return {text:out.join('\n'),sets:sets};}
function fvSetHtml(S,K){var C={before:'b','now':'n'};return '<div class="fvbn">'+S.map(function(s){var k=s[0].toLowerCase();return '<div class="'+(C[k]||'s')+'"><b>'+(k==='before'?'Before':k==='now'?'Now':'Should be')+'</b><span>'+fvLinks(fvNames(mdInline(s[1]),K||{}))+'</span></div>';}).join('')+'</div>';}
function fvPutSets(html,sets,K){return html.replace(/<p>\s*BNSET(\d+)X\s*<\/p>|BNSET(\d+)X/g,function(_,a,b){return fvSetHtml(sets[+(a||b)],K);});}
function fvFix(t){var segs=[],buf=[],code=null,lang='';String(t||'').split('\n').forEach(function(l){var f=l.match(/^\s*(```|~~~)\s*([\w-]*)/);
    if(f){if(code){segs.push({code:code,lang:lang});code=null;}else{segs.push({text:buf.join('\n')});buf=[];code=[];lang=f[2]||'';}return;}
    if(code)code.push(l);else buf.push(l);});
  if(code)buf=buf.concat(code);segs.push({text:buf.join('\n')});
  // One block holding both, marked by comment lines ("// before" … "// after"): split into a Before and an After block.
  // Comment lines before "// before" (such as "// OrderService.java") are shown above it as its caption; any code there keeps the block whole.
  var MK=/^\s*(\/\/|#|--|\/\*)\s*(before|after)\b[^\n]*$/i,CM=/^\s*(\/\/+|#+|--|\/\*+|\*)\s?/;
  segs=[].concat.apply([],segs.map(function(sg){if(!sg.code)return [sg];
    var bi=-1,ai=-1;sg.code.forEach(function(l,i){var m=l.match(MK);if(m){if(/before/i.test(m[2])&&bi<0)bi=i;else if(/after/i.test(m[2])&&bi>=0&&ai<0)ai=i;}});
    var pre=bi<0?[]:sg.code.slice(0,bi).filter(function(l){return l.trim();});
    if(bi<0||ai<0||pre.some(function(l){return !CM.test(l);}))return [sg];
    var cap=pre.map(function(l){return l.replace(CM,'').replace(/\s*\*\/\s*$/,'').trim();}).filter(Boolean).join(' · ');
    var trim=function(a){while(a.length&&!a[a.length-1].trim())a.pop();while(a.length&&!a[0].trim())a.shift();return a;};
    return (cap?[{text:cap}]:[]).concat([{text:'Before:'},{code:trim(sg.code.slice(bi+1,ai)),lang:sg.lang},{text:'After:'},{code:trim(sg.code.slice(ai+1)),lang:sg.lang}]);}));
  var role=function(i){var p=segs[i-1];if(!p||p.text==null)return '';var last=p.text.trim().split('\n').pop()||'';
    return /\bbefore\b/i.test(last)?'before':/\bafter\b/i.test(last)?'after':'';};
  segs.forEach(function(sg,i){if(sg.code)sg.role=role(i);});
  segs.forEach(function(sg,i){if(sg.role!=='before')return;for(var j=i+1;j<segs.length;j++)if(segs[j].code){if(segs[j].role==='after'){var k=fvLcs(sg.code,segs[j].code);sg.keep=k[0];segs[j].keep=k[1];sg.pair=true;segs[j].pair=true;}break;}});
  return segs.map(function(sg){if(sg.text!=null)return sg.text.trim()?md(sg.text):'';
    if(sg.pair)return fvCodeLines(sg.code,sg.keep,sg.role==='before'?'\u2212':'+',sg.role==='before'?'del':'add');
    if(sg.lang==='diff')return '<pre class="fvdiff">'+sg.code.map(function(l){var c=/^\+/.test(l)?'fvadd':/^-/.test(l)?'fvdel':'fvsame';return '<span class="'+c+'">'+(esc(l)||' ')+'</span>';}).join('')+'</pre>';
    return md('```'+sg.lang+'\n'+sg.code.join('\n')+'\n```');}).join('');}
// One line per recorded command: Claude Code's own description of it, else the requests it makes ("POST /api/orders").
function fvWhat(cmd,s){var d=fvArg(s,'description');if(d)return d;var w=fvWords(cmd).filter(function(x){return !/^(cd|echo|sleep)$/.test(x[0])&&!/^[A-Za-z_]\w*=/.test(x[0]);})[0];
  return w?w[0].replace(/^.*[\/\\]/,''):cmd.split(/\s+/)[0];}
var FV_CUT=/\.\.\. \(\d+ more characters\)\s*$/;
var FV_REQ=/curl|Invoke-WebRequest|Invoke-RestMethod|\biwr\b|\birm\b|wget|https?:\/\//i,FV_RUN=/(?:(?:^|[\s;&|(])(?:\.\/|\.\\)?|(?:^|[\n;&|({])\s*(?:(?:\w+=\S*|time)\s+)*["']?[^\s;&|(){}"'=<>]*[\\\/])(mvnw?|gradlew?|java|npm|npx|yarn|pytest|dotnet)(\.cmd|\.bat)?\b/i;
// 0.5.4 (Ayan, 17 Dec 2026): curl prints the status code 000 when nothing answered (the program not running yet); a
// first output line that ends in 000 from a command asking curl for the status code gets "(no answer)" after it
function noAnswer(cmd,line){return line&&/http_code/.test(cmd||'')&&/(^|[\s:=])000$/.test(line)?line+' (no answer)':line;}
// One recorded shell step that sends requests or builds/tests: its requests, outcome and first output line; a background
// request's answer from the agent's later read of its output. Used by Reproduce and by the Timeline rows.
function fvCmdItem(st,s,cmd){
    var all=(s.reader||[]).join('\n'),code=(all.match(/HTTP[ \/]?(?:1\.1 )?(\d{3})/)||[])[1],out,bg=/^\s+run_in_background: true/m.test(all);
    if(s.status==='FAILED'){var er=(s.reader||[]).filter(function(l){return /^Error: /.test(l);})[0];out='failed'+(er?': '+er.slice(7,160):'');}
    else if(st.done(s)===false||s.end==null)out='running';
    else if(bg)out='ran in the background: no response recorded with this step';
    else if(code==='000')out='no response (HTTP 000)';
    else if(code)out='HTTP '+code;
    else out=FV_REQ.test(cmd)?'no HTTP status recorded':'finished';
    var o=noAnswer(cmd,fvOut(s));if(o&&/^HTTP \d{3}$/.test(o))o='';
    var q=fvReqs(cmd),it={n:s.n,cmd:cmd,what:fvWhat(cmd,s),cut:FV_CUT.test(cmd),out:out,first:o.length>160?o.slice(0,160)+'\u2026':o,reqs:q.reqs,vars:q.vars,loop:q.loop,partial:q.partial,bg:bg};
    if(bg&&s.status!=='FAILED'){var b=fvBgAnswer(st,s);if(b){it.out=b.out;it.first=b.first;it.bgn=b.n;}}
    return it;}
function fvRepro(st){var L=[],started=false,ended=false;
  st.seen.forEach(function(s){if(ended)return;if(s.kind==='STOP'&&/^Program ended/.test(s.title)){ended=true;return;}   // after the program ended nothing is reproduced

    if(!started&&s.kind==='LAUNCH'&&/^Debug session started/.test(s.title)){started=true;L.push({start:true,n:s.n,text:'start '+(s.title.replace(/^Debug session started:?\s*/,'')||D.title||'the program')+' in debug mode from IntelliJ IDEA'});return;}
    if(s.kind==='BREAKPOINT'&&/set_breakpoint/.test(s.tool)&&s.status==='OK'){var c=fvArg(s,'condition');L.push({bp:true,n:s.n,text:s.title.replace(/^Set (breakpoint|logpoint)\s*:?\s*/i,'')+(c&&s.title.indexOf(c)<0?' if '+c:'')});return;}   // the title may already name the condition
    if(!isShell(s))return;var cmd=fvArg(s,'command');if(!cmd||!(FV_REQ.test(cmd)||FV_RUN.test(cmd)))return;
    var it=fvCmdItem(st,s,cmd);
    L.push(it);});
  return L;}
// REC-146 (R2; layout agreed 6 Dec 15:11-15:22, claude/code-changed-in-conclusion-design.md): the code the agent
// changed while it worked, as recorded from its editing tools, in the Conclusion under the suggested fix; a top bar chip
// leads there. Only when it changed code. A value of a recorded tool argument or result that may run over several lines
// (the lines after "  name:" indented further).
function edArg(s,name){var r=s.reader||[],re=new RegExp('^(\\s+)'+name+':(?: (.*))?$'),i,m=null;
  for(i=0;i<r.length;i++){m=re.exec(r[i]);if(m)break;}if(!m)return null;
  var ind=m[1].length,out=m[2]!=null?[m[2]]:[],j;
  for(j=i+1;j<r.length;j++){var l=r[j],li=l.match(/^\s*/)[0].length;
    if(l.trim()===''){out.push('');continue;}
    if(li<=ind)break;out.push(l.slice(Math.min(li,ind+2)));}
  while(out.length&&out[out.length-1]==='')out.pop();
  return out.join('\n');}
function edEntries(list){var out=[];(list||[]).forEach(function(s){if(akind(s)!=='ed'||s.status!=='OK'||s.end==null)return;
  var tool=s.tool||'',e={n:s.n,tool:tool};
  if(/^(Edit|MultiEdit|Write)$/.test(tool)){e.file=String(edArg(s,'file_path')||s.title.replace(/^\w+ /,'')).split(/[\\\/]/).pop();
    var orig=edArg(s,'originalFile'),old=edArg(s,'old_string'),neu=edArg(s,'new_string');
    if(tool==='Edit'&&old!=null&&neu!=null){var i=orig!=null&&old!==''?orig.indexOf(old):-1;
      if(i>=0){var ls=orig.lastIndexOf('\n',i-1)+1,le=orig.indexOf('\n',i+old.length);if(le<0)le=orig.length;
        e.line=orig.slice(0,i).split('\n').length;e.before=orig.slice(ls,le).split('\n');e.after=(orig.slice(ls,i)+neu+orig.slice(i+old.length,le)).split('\n');}
      else{e.before=old.split('\n');e.after=neu.split('\n');e.part=true;}}
    else if(tool==='Write')e.whole=true;else e.multi=true;}
  else if(s.args&&s.args.Changed){e.file=String(s.args.Changed);e.shell=true;e.cmd=s.title.replace(/^(Shell|PowerShell|Monitor)(: | command$)/,'');}
  else{e.file=s.title;e.other=true;}
  out.push(e);});return out;}
function edBlock(st){var E=edEntries(st.seen);if(!E.length)return '';
  // REC-264: the same net change per file as in Changes & Validation, not each edit's old and new text one after the other
  // (the lines that stay stood there twice); code first, a new test folded. Only when every edit could be added up.
  // REC-292: a file changed only by a shell command has no lines to add up: it is named, and the others stay as they are
  var v=cvState(st),sh=function(f){return !f.ops&&f.entries.every(function(e){return e.shell;});};if(v&&v.files.some(function(f){return f.ops;})&&v.files.every(function(f){return f.ops||sh(f);})){
    var F=v.files.filter(function(f){return !f.test;}).concat(v.files.filter(function(f){return f.test;}));
    return '<div class="fvp" id="fvcode"><h3>Code changed during this investigation <span class="tag obs">OBSERVED</span></h3>'
      +'<p class="fvobs">Recorded from the edits of the '+esc(agT())+': each file before the first edit compared with it after the last.</p>'
      +F.map(function(f){if(sh(f))return '<p class="fvcf"><code>'+esc(f.file)+'</code> &#183; '+fvSteps(f.entries.map(function(e){return e.n;}))+'</p><div class="fvmiss">Written by a shell command: its text is in the step. The lines before were not recorded.</div>';
        var nw=f.net&&f.net.isNew,l=0;f.ops.some(function(o){if(o[0]!=='=')l=o[2];return l;});
        var h='<p class="fvcf"><code>'+esc(f.file+(l&&!nw?':'+l:''))+'</code> '+(f.test?'<span class="cvtag">TEST</span> ':'')+'&#183; '+(nw?'new file, '+f.add+' lines':'<span class="cvp">+'+f.add+'</span> <span class="cvm2">\u2212'+f.del+'</span>')+' &#183; '+fvSteps(f.entries.map(function(e){return e.n;}))+'</p>';
        return nw&&F.length>1?'<details class="more" data-k="ed'+esc(f.file)+'"><summary>'+h.replace(/<\/?p[^>]*>/g,'')+'</summary>'+cvHunks(f.ops)+'</details>':h+cvHunks(f.ops);}).join('')+'</div>';}
  return '<div class="fvp" id="fvcode"><h3>Code changed during this investigation <span class="tag obs">OBSERVED</span></h3>'
    +'<p class="fvobs">Recorded from the edits of the '+esc(agT())+', in order: what it actually changed, not what it suggested.</p><div class="md">'
    +E.map(function(e){var how=e.shell?'by a shell command':e.other?esc(e.tool):esc(e.tool)+' tool';
      var h='<p class="fvcf"><code>'+esc(e.file+(e.line?':'+e.line:''))+'</code> &#183; '+fvStepLink(e.n)+' &#183; '+how+'</p>';
      if(e.before){var k=fvLcs(e.before,e.after);
        return h+fvCodeLines(e.before,k[0],'−','del')+fvCodeLines(e.after,k[1],'+','add')+(e.part?'<div class="note">only the changed text was recorded, not the whole lines</div>':'');}
      return h+'<div class="fvmiss">'+(e.shell?'The lines before and after were not recorded. The command: <code>'+esc(e.cmd)+'</code>'
        :e.whole?'The whole file was written; the lines before were not recorded.':e.multi?'Several changes in one call: see the step.':'The lines before and after were not recorded.')+'</div>';}).join('')
    +'</div></div>';}
function edChip(T){if(!isIJ()||!D||!D.steps)return '';var files={};
  edEntries(D.steps.filter(function(s){return T==null||s.start<=T;})).forEach(function(e){files[e.file]=1;});
  var n=Object.keys(files).length;
  if(!n)return '';
  // REC-154: the result of the checks after the change, as in the Changes & validation tab; a click opens that tab
  var stT=state(T==null?Infinity:T),v=cvState(stT),r=v&&v.res;
  if(r&&!stT.fin&&v.cur==='validate')r=['CHECKING','info','the '+agT()+' is checking the change'];
  return '<span class="chip edc" title="'+esc('The '+agT()+' changed code: '+Object.keys(files).join(', ')+(r?'. '+r[0]+': '+r[2]:'')+'. Click: Changes & validation')+'" onclick="return edGo()">&#9998; '+n+' FILE'+(n>1?'S':'')+' CHANGED'+(r?' &#183; '+esc(resWords(r,true)):'')+'</span>';}
// REC-160 (Ayan, 7 Dec 17:47): the kind of work, as in the report's file name: DEBUG until the agent changes code
// (a test it writes first is still debugging), then FIX
function kindChip(T){if(!isIJ()||!D||!D.steps)return '';var v=cvState(state(T==null?Infinity:T)),fix=!!(v&&v.CE.length);
  return '<span class="chip kindc'+(fix?' fix':'')+'" title="'+(fix?'Fix and verify: the '+esc(agT())+' changed code':'Debugging: no code changed')+'">'+(fix?'FIX':'DEBUG')+'</span>';}
function edGo(){if(typeof avOn!=='undefined'&&avOn)return avSet(null,'cv');
  setTimeout(function(){var e=document.getElementById('cv');if(e&&e.innerHTML)e.scrollIntoView({block:'start',behavior:'smooth'});else adToast('The code changes are listed in the Timeline');},80);return false;}
// REC-154 (fv-2b; Ayan 7 Dec 14:43-16:56, mockups M8 v3 and M9 v2): for IntelliJ recordings, what the agent did to the
// problem, from the recording alone (no agent tokens), live: the Overview tab (Reproduce, Find the cause, Change the
// code, Validate, Result; the stage going on glows) and the Changes & validation tab (the result, how the change was
// validated, what changed as one net change per file, the reported problem before and after, every check after the
// change). The result comes from the recorded test results; the agent's own verdict is shown beside it, marked AGENT.
var CV_TEST_RUN=/^IntelliJ test run: (.*) \(([^()]*)\)$/,
  CV_SHELL_TEST=/(?:(?:^|[\s;&|(])(?:\.\/|\.\\)?|(?:^|[\n;&|({])\s*(?:(?:\w+=\S*|time)\s+)*["']?[^\s;&|(){}"'=<>]*[\\\/])(mvnw?|gradlew?)(\.cmd|\.bat)?\b[^|;&]*\b(test|verify|check)\b/,
  CV_REQUEST=/(^|[\s;&|(])(curl|wget|http|Invoke-WebRequest|Invoke-RestMethod|iwr|irm)(\.exe)?\s/i;
// the command without changing into the project folder first; a short name saying what it does
function cvCmd(c){return String(c||'').replace(/^\s*(cd\s+("[^"]*"|'[^']*'|[^\s;&]+)\s*(&&|;)\s*)+/,'').trim();}
function cvCmdName(c){c=cvCmd(c);var m;
  if(/(?:(?:^|[\s;&|(])(?:\.\/|\.\\)?|(?:^|[\n;&|({])\s*(?:(?:\w+=\S*|time)\s+)*["']?[^\s;&|(){}"'=<>]*[\\\/])mvnw?(\.cmd)?\b/.test(c)){m=c.match(/-Dtest=['"]?([^\s'"]+)/);if(m)return 'Maven test: '+m[1];
    m=c.match(/(?:-pl|--projects)[ =]['"]?([^\s'"]+)/);return 'Maven: all tests'+(m?' of '+m[1]:'');}
  if(/(?:(?:^|[\s;&|(])(?:\.\/|\.\\)?|(?:^|[\n;&|({])\s*(?:(?:\w+=\S*|time)\s+)*["']?[^\s;&|(){}"'=<>]*[\\\/])gradlew?(\.bat)?\b/.test(c)){m=c.match(/--tests[ =]['"]?([^\s'"]+)/);return m?'Gradle test: '+m[1]:'Gradle: all tests';}
  if(/^(for|while|until)\s/.test(c))return 'A loop: '+c.split(/;\s*do\b/)[0].slice(0,60);
  return c.split('\n')[0].slice(0,70)+(c.length>70?'\u2026':'');}
function cvShellCmd(s){return String(edArg(s,'command')||s.title.replace(/^(Shell|PowerShell|Monitor)(: | command$)/,''));}
function cvIsTestTarget(s){var a=String(edArg(s,'configurationName')||edArg(s,'filePath')||s.title);
  return /test/i.test(a.split(/[\\\/]/).pop())||/[\\\/]src[\\\/]test[\\\/]/.test(a);}
// REC-294: a shell command after the change that is none of the known checks and does more than look at files, wait or
// tidy up: it may have been a test run this report does not know, so the report must not say that nothing was run
var CV_LOOKS=/^(?:cd|pushd|popd|ls|dir|cat|type|bat|less|more|head|tail|grep|egrep|rg|find|findstr|sed|awk|cut|tr|sort|uniq|wc|diff|cmp|jq|xargs|tee|echo|printf|git|rm|rmdir|del|mkdir|cp|copy|mv|move|touch|chmod|pwd|sleep|wait|timeout|which|where|command|stat|file|du|ps|netstat|lsof|tasklist|jps|sha256sum|md5sum|date|env|export|set|unset|read|true|false|exit|break|continue|test|Get-[A-Za-z]+|Select-[A-Za-z]+|Where-Object|ForEach-Object|Sort-Object|Format-[A-Za-z]+|Out-[A-Za-z]+|Write-[A-Za-z]+|Set-Location|Start-Sleep|Remove-Item|Copy-Item|Move-Item|New-Item|Test-Path|Test-NetConnection|Stop-Process)$/i,CV_WORDS=/^(?:while|until|if|then|elif|else|do|!|time|sudo)\s+/;
function cvUnknown(s,c){if(!isShell(s)||s.end==null||akind(s)!=='cmd')return false;if(c)return c.k==='notest'&&!c.held&&/^no test result recorded/.test(c.out);
  var cmd=cvShellCmd(s);if(CV_STOPS.test(cmd)||CV_REQUEST.test(cmd))return false;
  return cmd.replace(/<<-?\s*['"]?(\w+)['"]?([^\n]*)\n[\s\S]*?\n\s*\1(?=\s|$)/g,'$2').replace(/"(?:[^"\\]|\\.)*"|'[^']*'/g,'x').split(/&&|\|\||[;|&\n]/).some(function(p){
    p=p.replace(/^[\s({]+/,'');while(CV_WORDS.test(p))p=p.replace(CV_WORDS,'').trim();p=p.replace(/^(?:\w+=\S*\s*)+/,'');
    var w=(p.match(/^[^\s(){}<>]+/)||[''])[0];return /^[\w.~$\/\\:-]*[A-Za-z]/.test(w)&&!/^\d/.test(w)&&!CV_WORD.test(w)&&!CV_LOOKS.test(w.split(/[\\\/]/).pop().replace(/\.exe$/i,''));});}
var CV_WORD=/^(?:for|while|until|if|then|elif|else|fi|do|done|in|case|esac|x)$/;
function cvSteps(l){return (l.length>1?'steps ':'step ')+l.slice(0,6).join(', ')+(l.length>6?' and '+(l.length-6)+' more':'');}
// One check: {s, k: test|req|dbg|build|launch, name, ok (true/false/null), out (one line)}
// REC-223 (Ayan, 21 Dec 16:50: "all passed, yet orange"): a test check also knows which tests passed and failed by
// name, whether it ran the whole suite, and whether it ran with the fix taken out in the same command
// (git stash … git stash pop): such a run is expected to fail and is not a result for the final code. The command is
// recorded cut at 400 characters, so the pop is also seen in git's own output ("Dropped refs/stash"). A run that took
// the fix out and did not put it back (git checkout -- file) really ran the old code, so it stays an ordinary run.
// REC-229 (0.5.13; run of 21 Dec 18:3x): also the fix taken out with git checkout -- / git restore and put back by
// copying the fixed file in again (cp, copy, Copy-Item, mv, move) after the test, in the same command
var CV_REVERT=/\bgit\s+(checkout\s+(?:[^\s;&|]+\s+)?--\s+[^\s;&|]|restore\s+(?:--?[\w=-]+\s+)*[^\s;&|-])/,
  CV_PUTBACK=/(^|[;&|(]\s*|\n\s*)(cp|copy|Copy-Item|mv|move)\s/g;
// REC-231: of the requests in one command, the one that says most: one that changes something (POST, PUT, PATCH,
// DELETE), else one that is not a readiness or health check, else the first; with how many others the command sends
var CV_GREP_LINE=/^([\w.\/\\-]+:)?\d+:/,CV_STOPS=/(^|[;&|(]\s*|\n\s*|\$\(\s*)(taskkill|Stop-Process|pkill|kill)\s/,
  CV_REQ_START=/\b(curl|wget|Invoke-WebRequest|Invoke-RestMethod|iwr|irm)\b/g;
function cvPickRequest(cmd){var at=[],m;CV_REQ_START.lastIndex=0;while((m=CV_REQ_START.exec(cmd)))at.push(m.index);
  var R=[];at.forEach(function(a,i){var seg=cmd.slice(a,i+1<at.length?at[i+1]:cmd.length).split(/[;\n]|&&|\|\|/)[0],
      u=seg.match(/https?:\/\/[^\s'"`()|;&]+/);if(!u)return;
      var me=(seg.match(/(?:-X|--request|-Method)\s+['"]?(\w+)/i)||[0,''])[1]||(/\s(-d|--data|--data-raw|-Body)\b/.test(seg)?'POST':'GET');
      R.push({url:u[0],m:me.toUpperCase()});});
  if(!R.length)return null;
  // REC-233: a reset of the demo data, a login or a readiness check is preparation, not the request that checks the problem
  var prep=function(r){return /\/(ready|health|actuator|ping|status|reset|seed|login|auth|token)\b/i.test(r.url);};
  var best=R.filter(function(r){return r.m!=='GET'&&!prep(r);})[0]||R.filter(function(r){return r.m!=='GET';})[0]
    ||R.filter(function(r){return !prep(r);})[0]||R[0];
  return {url:best.url,m:best.m,more:R.length-1};}
// REC-273: waiting until a port answers, or looking whether it is closed again, is not a check of the problem
function cvProbe(s,cmd){var pick=cvPickRequest(cmd);if(!pick||pick.m!=='GET')return false;
  return /^\w+: wait until .+ answers/.test(s.title||'')||/http_code/.test(cmd)&&/^\s*(\D{0,20}\b)?0*000(?=\D|\d{4}\b)/.test(String(edArg(s,'stdout')||''))&&!/\bHTTP\/?[\d.]*\s+\d{3}\b/.test(String(edArg(s,'stdout')||''));}
function cvWithoutFix(cmd,out){if(CV_STASH.test(cmd)&&(CV_POP.test(cmd)||/Dropped refs\/stash/.test(out)))return true;
  var r=cmd.search(CV_REVERT),t=cmd.search(CV_SHELL_TEST);if(r<0||t<r)return false;
  CV_PUTBACK.lastIndex=0;var m;while((m=CV_PUTBACK.exec(cmd)))if(m.index>t)return true;return false;}
var CV_STASH=/\bgit\s+stash(\s+(push|save)\b|\s*(&&|;|\|\||\n|$))/,CV_POP=/\bgit\s+stash\s+pop\b/,CV_ONE_TEST=/(-Dtest=|--tests[ =]|-Dit\.test=)/,
  // REC-255: also a class started from the shell: java -cp target/classes org.example.Main
  CV_MAIN=/\bjava\s+(?:(?:-cp|-classpath|--class-path)\s+(?:"[^"]*"|'[^']*'|\S+)\s+|-[\w:.=\/\\-]+\s+)*((?:[a-z_][\w]*\.)+[A-Z][\w$]*)/,
  // REC-272: and one Maven runs: exec:java -Dexec.mainClass=org.example.Main
  CV_EXEC=/\bexec:java\b[^|;&]*-Dexec\.mainClass=["']?((?:[a-z_]\w*\.)*[A-Z][\w$]*)/,
  CV_SHELL_RUN={test:function(c){return /(spring-boot:run|\bbootRun\b|\bjava\s+(-\S+\s+)*-jar\s)/.test(c)||CV_MAIN.test(c)||CV_EXEC.test(c);}};
function cvMainOf(c){return ((c.match(CV_MAIN)||c.match(CV_EXEC)||['',''])[1]).split('.').pop();}
// REC-252 (0.5.16; runs of 26-27 Dec 2026): one name per test, Class.method, whoever ran it. IntelliJ lists a test by its
// display name, and a run of one class without the class; the run's own name has what is missing.
function cvTestName(run,raw,total){raw=String(raw).replace(/\(\)$/,'');if(/^[A-Z][\w$]*\.[A-Za-z_$][\w$]*$/.test(raw))return raw;
  if(total===1&&/^[A-Z][\w$]*\.[A-Za-z_$][\w$]*$/.test(run))return run;
  return /^[A-Z][\w$]*$/.test(run)&&/^[a-z_$][\w$]*$/.test(raw)?run+'.'+raw:raw;}
function cvCheck(s,ijTests){var c=cvCheck0(s,ijTests);if(c&&c.k==='test')cvMark(c,s);return c;}
function cvMark(c,s){c.pn=(s.reader||[]).map(function(l){var x=String(l).match(/^Passed: (.+?)( \(|$)/);return x?x[1]:null;}).filter(function(x){return x;});
  var ij=(s.title||'').match(CV_TEST_RUN),nm=function(n){return ij?cvTestName(ij[1],n,(c.passed||0)+(c.failed||0)):String(n).replace(/\(\)$/,'');};
  // why it failed, from its first failed test: "expected: <17> but was: <2>"
  c.fm=(s.reader||[]).map(function(l){var x=String(l).match(/^Failed: (.+?): (.+)$/);return x?x[2]:null;}).filter(function(x){return x;});
  c.pn=c.pn.map(nm);if(c.fn)c.fn=c.fn.map(nm);
  if(!isShell(s))return;var cmd=cvShellCmd(s);c.suite=!CV_ONE_TEST.test(cmd);
  if(cvWithoutFix(cmd,String(edArg(s,'stdout')||'')))cvCtrl(c);
  // REC-253: tests run in another working tree (git worktree add … HEAD) see the code without the change
  else{var w=cmd.search(/\bgit\s+worktree\s+add\b/);if(w>=0&&cmd.search(CV_SHELL_TEST)>w&&!D.steps.some(function(x){return x.n<s.n&&isShell(x)&&/\bgit\s+commit\b/.test(cvShellCmd(x));})){
    c.ctrl=c.clean=true;c.failedClean=(c.fn||[]).slice();c.out='in a clean copy without the change: '+c.out;}}}
// REC-254: a test that ran into a timeout while the program was held at a breakpoint says nothing about the problem
function cvHeld(c,L){return c.k==='test'&&!c.ok&&!c.ctrl&&c.fm&&c.fm.length>0&&c.fm.length>=(c.failed||1)&&c.fm.every(function(m){return /time(d )?-?out/i.test(m);})
  &&L.some(function(p){return p.kind==='STOP'&&/^Paused at/.test(p.title||'')&&p.start>=c.s.start&&(c.s.end==null||p.start<=c.s.end);});}
function cvCtrl(c){if(c.ctrl)return;var passed=!!c.ok;c.ctrl=true;c.ctrlWarn=passed;c.ok=!passed;
  c.out='without the fix: '+String(c.out||'').replace(/ \u00b7 failed: .*$/,'')+(passed?' \u00b7 it passes without the fix, so it may not catch the problem':' \u00b7 as a regression test should');}
// REC-233 (run of 22 Dec 00:30): the agent took its fix out with Edit (an edit that undoes an earlier edit exactly), ran
// the test, and put the fix back the same way. Such a pair of edits is not an attempt at a fix, and a test run between
// them is a run without the fix. Only when the fix was put back: an undo that stays is a real change.
function cvUndo(E){var ed=E.map(function(e){var s=D.steps[e.n-1];return {n:e.n,tool:e.tool,f:String(edArg(s,'file_path')||e.file),
      o:edArg(s,'old_string'),w:edArg(s,'new_string')};}).filter(function(x){return x.tool==='Edit'&&x.o!=null&&x.w!=null&&x.o!==x.w;}),
    skip={},win=[];
  ed.forEach(function(x,i){if(skip[x.n])return;
    for(var j=0;j<i;j++){var y=ed[j];if(skip[y.n]||y.f!==x.f||x.o!==y.w||x.w!==y.o)continue;
      for(var k=i+1;k<ed.length;k++){var z=ed[k];
        if(!skip[z.n]&&z.f===x.f&&z.o===x.w&&z.w===x.o){skip[x.n]=skip[z.n]=true;win.push([x.n,z.n]);return;}}}});
  return {skip:skip,win:win};}
// REC-296 (run of 29 Dec 2026 00:51): the fix taken out with git checkout -- / git restore in one command and copied back
// in a later one. The tests between are runs without the fix, as in REC-229. Only when a changed file is named by both and
// was not edited between: a change that is dropped for good stays an ordinary run. [[step, step]…]
function cvLast(p){return String(p).replace(/["']/g,'').split(/[\\\/]/).pop();}
function cvParked(L,CE){var S=L.filter(function(s){return isShell(s)&&s.status==='OK'&&s.end!=null;}).map(function(s){return {n:s.n,c:cvShellCmd(s)};}),out=[];
  S.forEach(function(x){var i=x.c.search(CV_REVERT);if(i<0)return;
    var seg=x.c.slice(i).split(/[;|\n]|&&/)[0],F=CE.filter(function(e){return e.n<x.n;}).map(function(e){return e.file;}).filter(function(f){return seg.split(/\s+/).some(function(w){return cvLast(w)===f;});});
    if(!F.length||cvCopiesTo(x.c.slice(i),F)>=0)return;
    var y=S.filter(function(q){return q.n>x.n&&cvCopiesTo(q.c,F)>=0;})[0];
    if(!y||CE.some(function(e){return e.n>x.n&&e.n<y.n&&F.indexOf(e.file)>=0;}))return;out.push({from:x.n,to:y.n,a:i,b:cvCopiesTo(y.c,F)});});
  return out;}
function cvCopiesTo(c,F){var re=/(?:^|[;&|(]\s*|\n\s*)(?:cp|copy|Copy-Item|mv|move)\s([^;&|\n]*)/g,m;
  while((m=re.exec(c))){var w=m[1].trim().split(/\s+/).filter(function(x){return !/^\d?>/.test(x);});if(w.length>1&&F.indexOf(cvLast(w[w.length-1]))>=0&&!/^["']?(\/tmp\/|\$)/.test(w[w.length-1]))return m.index;}return -1;}
// a test of the first command after the fix was taken out, of the last one before it was put back, or of a step between
function cvIsParked(P,c){return P.some(function(p){var n=c.s.n;if(n>p.from&&n<p.to)return true;if(n!==p.from&&n!==p.to)return false;
  var t=cvShellCmd(c.s).search(CV_SHELL_TEST);return t>=0&&(n===p.from?t>p.a:t<p.b);});}
function cvCheck0(s,ijTests){var t=s.title||'',tool=s.tool||'',m;
  if(s.end==null)return null;
  if((m=t.match(CV_TEST_RUN))){var c=String(s.args.Tests||''),f=+(c.match(/failed=(\d+)/)||[0,0])[1],p=+(c.match(/passed=(\d+)/)||[0,0])[1];
    if(/passed=0\b/.test(c)&&/failed=0\b/.test(c))return {s:s,k:'notest',name:m[1],ok:null,out:'no test ran'};   // REC-286: also a run in IntelliJ
    // which tests failed, from the step's "Failed: <test>: <message>" lines (REC-161: a failure must be visible by name)
    var fn=(s.reader||[]).map(function(l){var x=String(l).match(/^Failed: (.+?)(: |$)/);return x?x[1]:null;}).filter(function(x){return x;});
    return {s:s,k:'test',name:m[1],ok:s.status==='OK'&&f===0,out:m[2]+(fn.length?' \u00b7 failed: '+fn.join(', '):''),passed:p,failed:f,fn:fn};}
  if(tool==='execute_run_configuration'&&!ijTests&&cvIsTestTarget(s)){var x=edArg(s,'exitCode');
    if(x==null)return null;   // refused, or no result: not a test result (a refused call is listed with the refused calls)
    return {s:s,k:'test',name:String(edArg(s,'configurationName')||edArg(s,'filePath')||t).split(/[\\\/]/).pop().replace(/\.java$/,''),
      ok:x!=null&&x.trim()==='0',out:x!=null?(x.trim()==='0'?'passed (exit code 0)':'failed (exit code '+x.trim()+')'):'refused'};}
  if(isShell(s)){var cmd=cvShellCmd(s);
    if(CV_SHELL_TEST.test(cmd)){var tc=String(s.args&&s.args.Tests||''),tf=tc.match(/failed=(\d+)/),tp=tc.match(/passed=(\d+)/),
        tfn=(s.reader||[]).map(function(l){var x=String(l).match(/^Failed: (.+?)(: |$)/);return x?x[1]:null;}).filter(function(x){return x;});
      if(tf&&tp&&+tf[1]===0&&+tp[1]===0)return {s:s,k:'notest',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:null,out:'no test ran'};   // REC-280: every test excluded or skipped
      if(tf&&tp)return {s:s,k:'test',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:+tf[1]===0&&+tp[1]>0,out:tp[1]+' passed, '+tf[1]+' failed'+(tfn.length?' \u00b7 failed: '+tfn.join(', '):''),passed:+tp[1],failed:+tf[1],fn:tfn};
      // no JUnit reports read: Maven's own summary in the output, then the exit code it printed, then the step's status
      // (a command that ends with "; grep …" succeeds even when its tests failed: ShopFlow-fix-v4, 7 Dec 23:05)
      var so=String(edArg(s,'stdout')||''),tot=null,sum=[0,0,0],any=false,xm=so.match(/exit=(\d+)/),failNames=[];
      so.split('\n').forEach(function(l){var m=l.match(/Tests run: (\d+), Failures: (\d+), Errors: (\d+)(, Skipped: (\d+))?/);if(!m)return;
        var v=[+m[1],+m[2]+(+m[3]),+(m[5]||0)];if(/ -- in | in [\w.]+$/.test(l)){any=true;sum=[sum[0]+v[0],sum[1]+v[1],sum[2]+v[2]];}else tot=v;});
      so.replace(/([\w.$]+)\.([\w$]+)(\(\))? -- Time elapsed[^\n]*<<< (FAILURE|ERROR)!/g,function(_,c,m){failNames.push(c.split('.').pop()+'.'+m);return _;});
      var cnt=tot||(any?sum:null);
      if(cnt&&cnt[1]===0&&cnt[0]-cnt[2]<=0)return {s:s,k:'notest',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:null,out:'no test ran'};
      if(cnt){var pp=cnt[0]-cnt[1]-cnt[2];return {s:s,k:'test',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:cnt[1]===0&&pp>0,
        out:pp+' passed, '+cnt[1]+' failed'+(failNames.length?' \u00b7 failed: '+failNames.join(', '):''),passed:pp,failed:cnt[1],fn:failNames};}
      // REC-274: a failing exit code and nothing else: the build may have stopped before any test (a module it does not know)
      if(xm&&xm[1]!=='0'&&!/\b(FAIL|FAILED|FAILURE|failed|failures?|expected|AssertionError)\b/i.test(so))return {s:s,k:'notest',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:null,out:'no test result recorded (exit code '+xm[1]+')'};
      if(xm)return {s:s,k:'test',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:xm[1]==='0',out:xm[1]==='0'?'passed (exit code 0)':'failed (exit code '+xm[1]+')'};
      if(/BUILD FAILURE/.test(so))return {s:s,k:'test',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:false,out:'failed (BUILD FAILURE)'};
      // REC-252: nothing in the recording says how the tests ended. The command's own status is Maven's only when nothing
      // follows it: after "| grep" or "; tail" it is the last command's (27 Dec 2026: two commands that did not even
      // compile were shown as passed)
      var er=so.match(/^.*(COMPILATION ERROR|BUILD FAILED|Could not find|cannot find symbol|does not exist|\[ERROR\]).*$/m),
          at=cmd.search(CV_SHELL_TEST),rest=at<0?'':cmd.slice(at).replace(/^[\s;&|(]+/,'').replace(/"[^"]*"|'[^']*'/g,'x').replace(/\d?>&\d|&>/g,'');
      if(s.end&&(er||(s.status==='OK'&&/\||;/.test(rest.replace(/\|\|.*$/,'')))))return {s:s,k:'notest',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:er?false:null,
        out:er?'did not run: '+er[0].replace(/^(\s*\[ERROR\]\s*)+/,'').replace(/^\/?\S*[\\\/]([\w$]+\.(java|kt)):\[(\d+),\d+\]/,'$1:$3').trim().slice(0,110):'no test result recorded'};
      return {s:s,k:'test',name:cvCmdName(cmd),cmd:cvCmd(cmd),ok:s.status==='OK',out:s.status==='OK'?'passed':'failed'};}
    // REC-223: a program started from the shell is a start of the program, as a Run is
    if(CV_SHELL_RUN.test(cmd)&&!CV_REQUEST.test(cmd))return {s:s,k:'launch',name:cvMainOf(cmd)||cvCmd(cmd).split('\n')[0].slice(0,70),ok:s.status==='OK',
      out:s.status!=='OK'?'failed':edArg(s,'backgroundTaskId')?'started in the background':'started'};
    // REC-231 (0.5.14; run of 21 Dec 22:1x): a command that stops a process is clean-up, not a check of the problem,
    // even when it then asks a port whether it is free
    if(CV_STOPS.test(cmd))return null;
    if(CV_REQUEST.test(cmd)&&cvProbe(s,cmd))return null;
    if(CV_REQUEST.test(cmd)){var pick=cvPickRequest(cmd),u=pick?[pick.url]:cmd.match(/https?:\/\/[^\s'"`()|;&]+/),
        meth=pick?pick.m:(cmd.match(/(?:-X|--request|-Method)\s+['"]?(\w+)/i)||[0,''])[1];
      if(!meth)meth=/\s(-d|--data|--data-raw|-Body)\b/.test(cmd)?'POST':'GET';
      var so=String(edArg(s,'stdout')||''),hs=so.match(/\bHTTP(?:\/[\d.]+)?\s+(\d{3})\b/),   // REC-231: also curl's -w "HTTP %{http_code}"
        // REC-233: not a line of grep -n's output ("3:import …", "File.java:12:…") when the command also searched files
        first=noAnswer(cmd,so.split('\n').map(function(l){return l.trim();}).filter(function(l){return l&&!CV_GREP_LINE.test(l);})[0]||'');
      var out=s.status!=='OK'?'failed':edArg(s,'backgroundTaskId')?'sent in the background':hs?'HTTP '+hs[1]:first?first.slice(0,60)+(first.length>60?'\u2026':''):'no output',
        // REC-287: status code 000 first and nothing in the output that an answer would leave: the request was not answered
        none=/ \(no answer\)$/.test(first)&&!/\b[1-5]\d\d\b|[{\[]\s*["{]/.test(so);
      return {s:s,k:'req',name:(u?meth.toUpperCase()+' '+u[0].replace(/^https?:\/\/(localhost|127\.0\.0\.1)/,''):cmd.slice(0,80))+(pick&&pick.more?' + '+pick.more+' more':''),ok:s.status==='OK'&&!none?null:false,out:out};}
    return null;}
  if(akind(s)==='ps')return {s:s,k:'dbg',name:'Paused at '+(s.cls?s.cls+'.'+s.method+':'+s.line:t.replace(/^Paused at /,'')),ok:null,out:'paused',from:cvCaller(s)};
  if(tool==='xdebug_evaluate_expression'){var e=String(edArg(s,'expression')||'').replace(/\s+/g,' '),rd=s.reader||[],ri=rd.findIndex(function(l){return /^Result:/.test(l);}),
      r=ri<0?'':rd[ri].replace(/^Result:\s*/,'')||String(rd[ri+1]||'');
    return {s:s,k:'dbg',name:'Value of '+e.slice(0,70),ok:s.status==='OK'?null:false,out:s.status==='OK'?r.trim().slice(0,100):'refused',expr:e};}
  // IntelliJ's own build steps (the agent's build_project call is followed by one of them)
  if(/^Project build/.test(t))return {s:s,k:'build',name:'Build',ok:s.status==='OK',out:String(s.reader&&s.reader[0]||'').replace(/^Build /,'').replace(/\.$/,'')};
  if(s.kind==='LAUNCH'&&/^Debug session started/.test(t))return {s:s,k:'launch',name:t.replace(/^Debug session started:\s*/,''),ok:true,out:'started in the debugger'};
  if((m=t.match(/^IntelliJ launch: (.*) \(Run\)/))&&!/tests?$/i.test(m[1])&&!cvIsTestTarget({title:m[1],reader:[]}))
    return {s:s,k:'launch',name:m[1],ok:s.status==='OK',out:'started (Run)'};
  return null;}
// REC-267: a pause inside the JDK (an exception breakpoint stops where it is thrown): the project's line that called it
function cvCaller(s){var l=(s.reader||[]).filter(function(x){return /^Frames: /.test(x);})[0],F=l?l.slice(8).split(' < '):[];if(F.length<2||!/^\s*(java|javax|jdk|sun|kotlin)\./.test(F[0]))return '';
  var f=F.slice(1).filter(function(x){return !/^\s*(\(|java\.|javax\.|jdk\.|sun\.|kotlin\.)/.test(x);})[0],m=f&&f.trim().match(/([\w$]+\.[\w$<>]+:\d+)$/);return m?m[1]:'';}
// Net change of one file: the file before the first edit, every edit applied in order, then compared with it.
var CV_CUT=/((\.\.\.|\u2026) \(\d+ more characters\)$|^\s*\.\.\. \(\d+ lines not shown\)$)/m;   // a text the recorder shortened
function cvNet(steps){var text=null,isNew=false;
  for(var i=0;i<steps.length;i++){var s=steps[i],tool=s.tool;
    if(i===0){var o=edArg(s,'originalFile'),ty=edArg(s,'type');if(o==='null')o=null;
      if(o!=null&&!CV_CUT.test(o))text=o;else if(tool==='Write'&&(ty==='create'||o==null)){text='';isNew=true;}else return null;}
    if(tool==='Write'){var c=edArg(s,'content');if(c==null||CV_CUT.test(c))return null;text=c;continue;}
    var eds=[];
    if(tool==='Edit')eds=[{o:edArg(s,'old_string'),n:edArg(s,'new_string'),all:/true/.test(edArg(s,'replace_all')||'')}];
    else if(tool==='MultiEdit'){try{eds=JSON.parse(edArg(s,'edits')).map(function(x){return {o:x.old_string,n:x.new_string,all:!!x.replace_all};});}catch(z){return null;}}
    else return null;
    for(var k=0;k<eds.length;k++){var d=eds[k];if(d.o==null||d.n==null||d.o===''||text.indexOf(d.o)<0)return null;
      text=d.all?text.split(d.o).join(d.n):text.replace(d.o,function(){return d.n;});}}
  return {before:isNew?[]:String(edArg(steps[0],'originalFile')||'').split('\n'),after:text.split('\n'),isNew:isNew};}
function cvDiff(a,b){if(a.length*b.length>4e6)return null;var k=fvLcs(a,b),inA=k[0],inB=k[1],ops=[],i=0,j=0;
  while(i<a.length||j<b.length){if(i<a.length&&!inA[i]){ops.push(['-',a[i],i+1]);i++;}else if(j<b.length&&!inB[j]){ops.push(['+',b[j],j+1]);j++;}
    else{ops.push(['=',b[j],j+1]);i++;j++;}}
  return ops;}
// REC-263 (Ayan, 27 Dec 2026 00:24: "what exactly changed in the query?"): in a changed line, the part that changed is
// marked: findTop40ByCustomerIdOrderByCreatedAt[Desc]. Word by word; inside one replaced word, what its two versions do not
// share at the start and the end. Long lines, and lines that share little, are not marked. {del, add}: HTML, or null.
function cvInline(a,b){if(a.length>400||b.length>400)return null;var T=function(l){return l.match(/[\w$]+|\s+|[^\w\s$]/g)||[];},x=T(a),y=T(b);if(!x.length||!y.length||x.length*y.length>40000)return null;
  var k=fvLcs(x,y),kept=0,h=['',''],i=0,j=0,mk=function(s){return s.trim()?'<mark>'+esc(s)+'</mark>':esc(s);};x.forEach(function(t,n){if(k[0][n]&&t.trim())kept+=t.length;});
  if(kept<0.35*Math.min(a.trim().length,b.trim().length))return null;
  while(i<x.length||j<y.length){var d='',e='',di=i,ej=j;while(i<x.length&&!k[0][i])d+=x[i++];while(j<y.length&&!k[1][j])e+=y[j++];
    if(d||e){var p=0,q=0;if(i-di===1&&j-ej===1&&/^[\w$]+$/.test(d+e)){while(p<d.length&&p<e.length&&d[p]===e[p])p++;while(q<d.length-p&&q<e.length-p&&d[d.length-1-q]===e[e.length-1-q])q++;if(p+q<3)p=q=0;}
      h[0]+=esc(d.slice(0,p))+mk(d.slice(p,d.length-q))+esc(d.slice(d.length-q));h[1]+=esc(e.slice(0,p))+mk(e.slice(p,e.length-q))+esc(e.slice(e.length-q));}
    if(i<x.length)h[0]+=esc(x[i++]);if(j<y.length)h[1]+=esc(y[j++]);}
  return {del:h[0],add:h[1]};}
// the pairs of a removed and an added line, in runs of the same length or by what they share: op index to its HTML
function cvMarks(ops){var out={},i=0;while(i<ops.length){if(ops[i][0]!=='-'){i++;continue;}var d=[],a=[];while(i<ops.length&&ops[i][0]==='-')d.push(i++);while(i<ops.length&&ops[i][0]==='+')a.push(i++);
    var from=0;if(d.length*a.length<=100)d.forEach(function(x){for(var j=from;j<a.length;j++){var m=cvInline(ops[x][1],ops[a[j]][1]);if(m){out[x]=m.del;out[a[j]]=m.add;from=j+1;return;}}});}
  return out;}
function cvHunks(ops){var keep={},C=2,mk=cvMarks(ops);ops.forEach(function(o,i){if(o[0]!=='=')for(var d=-C;d<=C;d++)keep[i+d]=1;});
  var h='',gap=false;ops.forEach(function(o,i){if(!keep[i]){gap=true;return;}
    if(gap&&h)h+='<span class="cvgap">⋯</span>';gap=false;
    h+='<span class="'+(o[0]==='-'?'cvdel':o[0]==='+'?'cvadd':'cvctx')+'"><span class="cvln">'+(o[0]==='-'?'':o[2])+'</span><span class="fvmk">'+(o[0]==='='?' ':o[0]==='-'?'−':'+')+'</span>'+(mk[i]||esc(o[1])||' ')+'</span>';});
  return '<pre class="cvdiff">'+h+'</pre>';}
function cvIsTestFile(p){return /[\\\/]src[\\\/]test[\\\/]/.test(p)||/(Test|Tests|IT)\.(java|kt)$/.test(p);}
// The whole picture at the page's time: changes, checks, stages and the result.
// Worked out once per change of the recording, not on every draw (the net change compares whole files)
var CV_MEMO={k:null,v:null},CV_NET={};
function cvState(st){if(!isIJ()||!D||!D.steps)return null;
  var key=D.steps.length+'|'+st.seen.length+'|'+st.seen.filter(function(s){return st.done(s);}).length+'|'+!!st.fin+'|'+(st.seen.length?st.seen[st.seen.length-1].n:0);
  if(CV_MEMO.k===key&&CV_MEMO.d===D)return CV_MEMO.v;var v=cvState0(st);CV_MEMO={k:key,d:D,v:v};return v;}
function cvState0(st){
  var L=st.seen,ijTests=D.steps.some(function(s){return CV_TEST_RUN.test(s.title||'');}),E=edEntries(L);
  var checks=[];L.forEach(function(s){if(!st.done(s))return;var c=cvCheck(s,ijTests);if(!c)return;
    // REC-233: one command that starts the program and then sends requests to it is both
    if(c.k==='req'&&CV_SHELL_RUN.test(cvShellCmd(s)))checks.push({s:s,k:'launch',name:cvCmd(cvShellCmd(s)).split('\n')[0].slice(0,70),
      ok:s.status==='OK',out:s.status!=='OK'?'failed':'started'});
    checks.push(c);
    // REC-272: one command that runs the tests and then the program is both
    if((c.k==='test'||c.k==='notest')&&isShell(s)&&cvMainOf(cvShellCmd(s))&&!c.ctrl)checks.push({s:s,k:'launch',name:cvMainOf(cvShellCmd(s)),ok:true,out:'started in the same command'});});
  // REC-281: a run of the class lists a test by its display name, a run of the test alone says which method that is
  var also={};checks.forEach(function(c){var m=c.k==='test'&&(c.s.title||'').match(CV_TEST_RUN);if(!m||!/^[A-Z][\w$]*\.[a-z_$][\w$]*$/.test(m[1])||(c.passed||0)+(c.failed||0)!==1)return;
    var l=(c.s.reader||[]).map(function(x){return String(x).match(/^(?:Failed: (.+?)(?:: .*)?|Passed: (.+?)(?: \([^()]*\))?)$/);}).filter(Boolean)[0];if(l)also[m[1].split('.')[0]+'|'+(l[1]||l[2])]=m[1];});
  checks.forEach(function(c){var m=c.k==='test'&&(c.s.title||'').match(CV_TEST_RUN);if(!m)return;var f=function(n){return also[m[1]+'|'+n]||n;};c.pn=(c.pn||[]).map(f);c.fn=(c.fn||[]).map(f);});
  checks.forEach(function(c){if(cvHeld(c,L)){c.k='notest';c.held=true;c.ok=null;c.out='stopped by a timeout while the program was held at a breakpoint: not a result';}});
  // the start of a test in the debugger is that test run, not a program started before the change
  var runs={};checks.forEach(function(c){if((c.k==='test'||c.k==='notest')&&CV_TEST_RUN.test(c.s.title||''))runs[c.name]=1;});checks.forEach(function(c){if(c.k==='launch'&&runs[c.name])c.ofTest=true;});
  var U=cvUndo(E);checks.forEach(function(c){if(c.k==='test'&&U.win.some(function(w){return c.s.n>w[0]&&c.s.n<w[1];}))cvCtrl(c);});   // a step still running is the running line
  // The change under validation is the change to the code; a test the agent writes is how it checks, so a test written
  // and run before the code changes reproduces the problem. Only test files changed: once the agent has finished, those
  // are the change; while it works, it may still be preparing the check.
  var code=E.filter(function(e){return !cvIsTestFile(String(edArg(D.steps[e.n-1],'file_path')||e.file));}),CE=code.length?code:st.fin?E:[];
  var first=CE.length?CE[0].n:Infinity,last=CE.length?CE[CE.length-1].n:Infinity;
  var PK=cvParked(L,E);if(PK.length)checks.forEach(function(c){if(c.k==='test'&&cvIsParked(PK,c))cvCtrl(c);});
  var before=checks.filter(function(c){return c.s.n<first;}),
    // REC-292: one shell command that wrote a file and then ran the tests: a check of that change
    then=function(c,n){if(c.s.n!==n||c.k!=='test'&&c.k!=='notest'||!c.s.args||!c.s.args.Changed)return false;var q=cvShellCmd(c.s),i=q.indexOf(String(c.s.args.Changed));return i>=0&&CV_SHELL_TEST.test(q.slice(i));},
    after=checks.filter(function(c){return c.s.n>last||then(c,last);}),
    sinceFirst=checks.filter(function(c){return c.s.n>first||then(c,first);});
  var files=[],byFile={};E.forEach(function(e){var s=D.steps[e.n-1],p=String(edArg(s,'file_path')||e.file);
    if(!byFile[p]){byFile[p]={path:p,file:e.file,entries:[],steps:[]};files.push(byFile[p]);}byFile[p].entries.push(e);byFile[p].steps.push(s);});
  files.forEach(function(f){f.test=cvIsTestFile(f.path);var all=f.entries.every(function(e){return /^(Edit|MultiEdit|Write)$/.test(e.tool);});
    var nk=f.path+'|'+f.entries.map(function(e){return e.n;}).join(',');
    if(!(nk in CV_NET)){var net=all?cvNet(f.steps):null;CV_NET[nk]={net:net,ops:net?cvDiff(net.before,net.after):null};}
    f.net=CV_NET[nk].net;f.ops=CV_NET[nk].ops;
    f.add=f.ops?f.ops.filter(function(o){return o[0]==='+';}).length:0;f.del=f.ops?f.ops.filter(function(o){return o[0]==='-';}).length:0;});
  var latest=function(list){var m={},o=[];list.forEach(function(c){m[c.name]=c;});Object.keys(m).forEach(function(k){o.push(m[k]);});return o;};
  var afterT=after.filter(function(c){return c.k==='test'&&!c.ctrl;}),ctrlAfter=sinceFirst.filter(function(c){return c.k==='test'&&c.ctrl;});
  var testsAfter=latest(afterT),
    failedBefore=[].concat.apply([],before.filter(function(c){return c.k==='test'&&!c.ok;}).map(function(c){return [c.name].concat((c.fn||[]).map(function(n){return n.replace(/\(\)$/,'');}));})),
    cases=cvCases(afterT),attempts=cvAttemptCount(CE.filter(function(e){return !U.skip[e.n];}),sinceFirst.filter(function(c){return !c.ctrl;})),
    launchedBefore=before.some(function(c){return c.k==='launch'&&!c.ofTest;}),launchedAfter=after.some(function(c){return c.k==='launch'&&!c.ofTest;}),
    reqAfter=after.filter(function(c){return c.k==='req';}),dbgAfter=after.filter(function(c){return c.k==='dbg';}),
    res=null;
  if(CE.length){
    var isCk=function(c){return c.k!=='build'&&c.k!=='notest';},asked=cvAsked(cases),askedBad=asked.filter(function(c){return !c.ok;});
    if(!sinceFirst.some(isCk))res=['NOT VALIDATED','bad','nothing was run or checked after the change'];
    else if(!after.some(isCk))res=['CHANGED AGAIN AFTER THE LAST CHECK','warn','the code changed after the last check, so nothing checked the final code'];
    else if(cases.length){var pass=cases.filter(function(c){return c.ok;}),fail=cases.filter(function(c){return !c.ok;}),still=fail.filter(function(c){return failedBefore.indexOf(c.name)>=0;}),
        warnCtrl=ctrlAfter.some(function(c){return c.ctrlWarn;}),nf=warnCtrl?'; a test also passed without the fix, so it may not catch the problem':'';
      // REC-253: the tests the prompt names decide; another test that fails is named after them, with what is known about it
      var known=function(c){return failedBefore.indexOf(c.name)>=0?'before the change':sinceFirst.filter(function(x){return x.ctrl&&(x.clean?x.failedClean:x.fn||[]).indexOf(c.name)>=0;}).length?'without the change':'';},
          kn=fail.filter(known),un=fail.filter(function(c){return !known(c);}),nms=function(l){return l.map(function(c){return c.name;}).join(', ');};
      res=asked.length&&!askedBad.length&&fail.length?['REPORTED',un.length?'warn':'ok',nms(asked)+(asked.length>1?' passed in their latest run':' passed in its latest run')
          +(kn.length?'. Not part of this problem: '+nms(kn)+' '+(kn.length>1?'fail':'fails')+' '+known(kn[0])+' too':'')
          +(un.length?'. Also failed: '+nms(un)+'; the recording does not show whether '+(un.length>1?'they':'it')+' failed before the change':'')]
        :askedBad.length&&!still.length?['FAILED','bad',nms(askedBad)+(askedBad.length>1?' fail':' fails')+' after the change']
        :still.length||!pass.length?['FAILED','bad',still.length?still.map(function(c){return c.name;}).join(', ')+' still fails after the change':'every test run after the change failed']
        :!fail.length?['PASSED',warnCtrl?'warn':'ok',(attempts>1?'every test passed in its latest run after the last change, after '+attempts+' attempts at a fix':'every test run after the last change passed')+nf]
        :['MIXED','warn',pass.length+' of '+cases.length+' tests passed in their latest run after the change; failed: '+fail.map(function(c){return c.name;}).join(', ')];}
    else if(launchedBefore&&!launchedAfter&&reqAfter.length)res=['CHECKED THE OLD PROGRAM','warn','requests went to the program started before the change; it was not started again'];
    else res=['CHECKED WITH NO TEST RESULT','info','checked with '+([reqAfter.some(function(c){return c.ok!==false;})?'requests':reqAfter.length?'requests that failed':'',launchedAfter?'the program started again':'',dbgAfter.length?'the debugger':''].filter(Boolean).join(' and ')||'a command without a test result')+', no test was run'];}
  // REC-274: a test that fails without the change and with it says nothing about the fix
  var red=cases.filter(function(c){return !c.ok;}).map(function(c){return c.name;});
  ctrlAfter.forEach(function(c){if(!c.clean&&!c.ctrlWarn&&(c.fn||[]).length&&c.fn.every(function(n){return red.indexOf(n)>=0;}))c.out=c.out.replace(' \u00b7 as a regression test should',' \u00b7 it fails with the change too, so the change did not cause it');});
  // The first pause in the debugger: a regression test written and run after it, before the change, prepares the fix
  // (stage 3), so the stages never go backwards (Ayan, 7 Dec 22:53: "Find the cause green before Reproduce")
  var fp=Infinity;checks.forEach(function(c){if(c.k==='dbg'&&/^Paused/.test(c.name)&&c.s.n<fp)fp=c.s.n;});
  // The stage going on (live only): the newest step that belongs to one
  var cur=null;if(!st.fin){for(var i=L.length-1;i>=0&&!cur;i--){var s=L[i];
    if(akind(s)==='ed')cur=s.n<first&&cvIsTestFile(String(edArg(s,'file_path')||''))?(s.n>fp?'change':'repro'):'change';else{var c=cvCheck(Object.assign({},s,{end:s.end==null?0:s.end}),ijTests);
      if(c)cur=s.n>first?'validate':c.k==='dbg'?'cause':(c.k==='test'||c.k==='notest')&&s.n>fp?'change':c.k==='req'&&s.n>fp?'cause':'repro';else if(/^xdebug_|breakpoint/.test(s.tool||''))cur=s.n>first?'validate':'cause';}}}
  // a test written before the first code change is the check being prepared: before the first pause it reproduces the
  // problem (Reproduce), after it it is the regression test for the fix (Change the code); either way not the change
  files.forEach(function(f){var before=f.test&&f.entries.every(function(e){return e.n<first;});f.late=before&&f.entries[0].n>fp;f.prep=before&&!f.late;});
  // REC-294: "nothing was run" only when that is so
  var other=res&&/^(NOT VALIDATED|CHANGED AGAIN)/.test(res[0])?L.filter(function(s){var at=res[0]==='NOT VALIDATED'?first:last;return s.n>at&&st.done(s)&&cvUnknown(s,checks.filter(function(c){return c.s.n===s.n;})[0]);}).map(function(s){return s.n;}):[];
  if(other.length)res=res[0]==='NOT VALIDATED'?['NO TEST RESULT RECOGNIZED','warn','the '+agT()+' ran commands after the change ('+cvSteps(other)+'), but this report found no test result in them; look at the step'+(other.length>1?'s':'')]
    :[res[0],'warn','the code changed after the last check this report recognized; commands ran after it ('+cvSteps(other)+'), but no test result was found in them'];
  var answered=0;L.forEach(function(s){if(/^When the .+ answered: /.test(s.title||''))answered=s.n;});
  return {E:E,CE:CE,files:files,checks:checks,answered:answered,other:other,before:before,after:after,sinceFirst:sinceFirst,first:first,last:last,res:res,cur:cur,
    outB:cvOutputs(L.filter(function(s){return s.n<first;}),st),outA:cvOutputs(L.filter(function(s){return s.n>last;}),st),
    fp:fp,testsAfter:testsAfter,failedBefore:failedBefore,cases:cases,ctrlAfter:ctrlAfter,attempts:attempts,launchedBefore:launchedBefore,launchedAfter:launchedAfter,reqAfter:reqAfter,dbgAfter:dbgAfter,
    running:(function(){var open=L.filter(function(s){return !st.done(s);}).pop();if(!open)return null;
    return L.some(function(s){return st.done(s)&&s.start>open.start;})?null:open;})()};}
// REC-253: the tests the prompt names by their method, among those that ran after the change
function cvAsked(cases){var q=String(D&&D.request||'');return cases.filter(function(c){var m=c.name.match(/^[\w$]+\.([A-Za-z_$][\w$]*)$/);
  return m&&m[1].length>5&&new RegExp('(^|[^\\w$])'+m[1].replace(/\$/g,'\\$')+'(?![\\w$])').test(q);});}
// REC-256: what the program itself printed, before the change and after it: the output the agent read of a run in IntelliJ
// (its tool, or the log file ij_run__Name_n.log) or of a start from the shell. [{n, prog, lines}]
function cvOutputs(L,st){var out=[],prog='';
  L.forEach(function(s){var m;if((m=(s.title||'').match(/^(?:Debug session started|IntelliJ launch): (.+?)(?: \((?:Run|Debug)\))?$/)))prog=m[1];
    if(!st.done(s)||s.status!=='OK')return;var tool=s.tool||'',t=null,p=prog;
    if(tool==='xdebug_get_process_output')t=edArg(s,'output');
    else if(tool==='execute_run_configuration'){t=edArg(s,'output');p=String(edArg(s,'configurationName')||edArg(s,'filePath')||prog).split(/[\\\/]/).pop().replace(/\.(java|kt)$/,'');}
    else if(tool==='Read'&&(m=(s.title||'').match(/^Read ij_run__(.+)_\d+\.log/))){p=m[1];t=String(edArg(s,'content')||'');
      if(!t){t=(String(edArg(s,'file')||'').match(/"content":"((?:[^"\\]|\\.)*)/)||['',''])[1].replace(/\\r/g,'').replace(/\\n/g,'\n').replace(/\\t/g,'\t').replace(/\\(["\\])/g,'$1');}}
    else if(isShell(s)){var c=cvShellCmd(s);if(cvMainOf(c)){p=cvMainOf(c);t=edArg(s,'stdout');
        // REC-272: beside the tests in one command: without the build tool's own lines
        if(t!=null&&CV_SHELL_TEST.test(c))t=String(t).split('\n').filter(function(l){return !/^\s*(\[(INFO|ERROR|WARNING|DEBUG)\]|---.*:\s*$|[\w ]*exit=\d+\s*$|Tests run:|BUILD )/.test(l);}).join('\n');}
      else if((m=c.match(/ij_run__([\w$.-]+?)_\d+\.log/))){p=m[1];t=edArg(s,'stdout');}}
    if(t==null||!p||/tests?$/i.test(p.split('.')[0])||/Test\b/.test(p))return;
    var lines=String(t).split('\n').map(function(l){return l.replace(/\r/g,'').replace(/\s+$/,'');}).filter(function(l){
      return l.trim()&&!/^\s*(at |\.\.\. \d+ more|Caused by:)/.test(l)&&!/^\s*(\d{4}-\d\d-\d\d[T ]\d|[A-Z][a-z]{2} \d\d?, \d{4})/.test(l)&&!/^\s*[-=_*]{4,}\s*$/.test(l)&&!/^\d+:?##teamcity|^##teamcity/.test(l);});
    if(lines.length)out.push({n:s.n,prog:p.split('.').pop(),lines:lines});});return out;}
// The lines of the two outputs that say the same thing with another number: "Rejected: 0" and "Rejected: 1"
function cvOutDiff(a,b){// REC-284: a shell and IntelliJ's log can write one character differently (a no-break space, a currency sign): not a difference
  var plain=function(l){return l.replace(/[^\x21-\x7e]+|\?/g,' ').trim();},key=function(l){l=plain(l);return l.split(/\s+/)[0]+'|'+l.replace(/[-+]?\d[\d.,:]*%?/g,'#').replace(/\s+/g,' ').trim();},
    bag=function(x,y){var m={},Y=y.map(plain);x.forEach(function(l){if(Y.indexOf(plain(l))>=0)return;var k=key(l);(m[k]=m[k]||[]).push(l.trim());});return m;},A=bag(a,b),B=bag(b,a);
  return Object.keys(A).filter(function(k){return /#/.test(k)&&B[k]&&A[k].length===1&&B[k].length===1;}).map(function(k){return [A[k][0].replace(/[\s\ufffd]+/g,' '),B[k][0].replace(/[\s\ufffd]+/g,' ')];});}
// REC-223: each test's latest result after the last change, by the test's own name when the run listed it (JUnit
// reports), else by the run; a whole-suite run that passed counts for every test before it
// reports), else by the run; a run without names counts for the tests an earlier run of the same name listed
function cvCases(tests){var m={},o=[],byRun={};
  var put=function(k,ok,c){if(!(k in m))o.push(k);m[k]={name:k,ok:ok,c:c};(byRun[c.name]=byRun[c.name]||{})[k]=1;};
  tests.forEach(function(c){if(c.suite&&c.ok&&!(c.fn&&c.fn.length))o.forEach(function(k){m[k]={name:k,ok:true,c:c};});
    var named=(c.pn||[]).map(function(n){return [String(n).replace(/\(\)$/,''),true];}).concat((c.fn||[]).map(function(n){return [n.replace(/\(\)$/,''),false];}));
    if(named.length)named.forEach(function(x){put(x[0],x[1],c);});else{Object.keys(byRun[c.name]||{}).forEach(function(k){m[k]={name:k,ok:!!c.ok,c:c};});put(c.name,!!c.ok,c);}});
  return o.map(function(k){return m[k];});}
// how many times the code was changed and then checked: a new attempt starts with a change after a check
function cvAttemptCount(CE,since){var n=0,last=-1,checks=since.filter(function(c){return c.k!=='build';});
  checks=checks.filter(function(c){return c.k!=='notest';});CE.forEach(function(e){if(n===0||checks.some(function(c){return c.s.n>last&&c.s.n<e.n;}))n++;last=e.n;});return n;}
var CV_COL={ok:'#15803d',bad:'#b91c1c',warn:'#b45309',info:'#475569'};   // white text on each, light and dark
function cvLinks(list){return fvSteps(list.map(function(c){return c.s?c.s.n:c.n;}));}
// why it failed, when one test failed and the recorded reason is short enough to read
function cvWhy(c){var m=c.k==='test'&&!c.ctrl&&c.fm&&c.fm.length===1&&!c.ok?c.fm[0].replace(/^(?:[\w$]+\.)+([A-Z][\w$]*(?:Error|Exception))/,'$1').replace(/\s+/g,' '):'';if(/^(\w+Error: )?Expecting\b/.test(m)&&/\[[^\]]{60,}/.test(m))return '';return m.length>130?m.slice(0,130).replace(/\s+\S*$/,'')+'\u2026':m;}
function cvLine(c){return esc(c.name)+' &#183; <b>'+esc(c.out||'')+'</b> '+fvStepLink(c.s.n)+(cvWhy(c)?' <span class="cvwhy">'+esc(cvWhy(c))+'</span>':'')+(CV_OV&&c.cmd?'<code class="cvcmd">'+esc(c.cmd)+'</code>':'');}
// REC-288: the step that shows how a test ended for the agent: its latest run up to the agent's answer when that ended the
// same way, not a run you started afterwards; else the latest run
function cvStepOf(v,x){if(!v.answered||x.c.s.n<=v.answered)return x.c.s.n;
  var y=cvCases(v.after.filter(function(c){return c.k==='test'&&!c.ctrl&&c.s.n<=v.answered;})).filter(function(c){return c.name===x.name&&c.ok===x.ok;})[0];return (y||x).c.s.n;}
// REC-265: the tests that failed before the change and passed in their latest run after it: {name, b, a} (steps)
function cvFlips(v){var ask=cvAsked(v.cases).map(function(c){return c.name;}),bad=cvCases(v.before.filter(function(c){return c.k==='test'&&!c.ctrl;})).filter(function(c){return !c.ok;}),out=[];
  bad.forEach(function(c){var a=v.cases.filter(function(x){return x.name===c.name;})[0];if(a&&a.ok)out.push({name:c.name,b:c.c.s.n,a:cvStepOf(v,a),ask:ask.indexOf(c.name)>=0});});
  return out.sort(function(x,y){return y.ask-x.ask;});}
// REC-256: the same thing before the change and after the last one, what was reported first: the program's own output, then
// each test by name whoever ran it, then the other checks. {pairs: [[check, check]…], quiet: tests that passed both times}
function cvOutFirst(L){var ids=String(D.request||'').match(/\b[A-Za-z]+[-_#]?\d[\w-]*/g)||[],w=function(d){return ids.some(function(i){return d[0].indexOf(i)>=0;})?1:0;};   // the line of the one the prompt names first
  return L.filter(w).concat(L.filter(function(d){return !w(d);}));}
function cvPairs(v){var pairs=[],bm={},am={},rowsX=[],quiet=0,skipC=function(c){return /^(build|launch|notest)$/.test(c.k)||c.ctrl||/^Paused at /.test(c.name);},
    outA=v.outA.length?v.outA[v.outA.length-1]:null,outB=v.outB.length?v.outB[v.outB.length-1]:null;
  v.before.forEach(function(c){if(!skipC(c))bm[c.k+'|'+c.name]=c;});v.after.forEach(function(c){if(!skipC(c))am[c.k+'|'+c.name]=c;});
  var one=function(what,b,bn,a,an){rowsX.push([{name:what,out:b,s:{n:bn}},{name:what,out:a,s:{n:an}}]);};
  if(outB&&outA&&outA.prog===outB.prog)cvOutFirst(cvOutDiff(outB.lines,outA.lines)).slice(0,8).forEach(function(d){one('Output of '+outB.prog,d[0],outB.n,d[1],outA.n);});
  var tb=cvCases(v.before.filter(function(c){return c.k==='test'&&!c.ctrl;})),ta={},ask=cvAsked(v.cases).map(function(c){return c.name;});v.cases.forEach(function(c){ta[c.name]=c;});
  tb=tb.filter(function(c){return /^[\w$]+\.[\w$]+$/.test(c.name)&&ta[c.name];}).sort(function(x,y){var w=function(c){return (ask.indexOf(c.name)>=0?1:0)+(c.ok?0:2);};return w(y)-w(x);});   // what failed first
  tb.forEach(function(c){var a=ta[c.name];if(c.ok&&a.ok&&ask.indexOf(c.name)<0){quiet++;return;}one(c.name,c.ok?'passed':'failed',c.c.s.n,a.ok?'passed':'failed',a.c.s.n);});
  var named=function(c){return c.k==='test'&&(c.pn||[]).concat(c.fn||[]).some(function(n){return tb.some(function(x){return x.name===n;});});};
  var bare=function(c){return c.expr&&c.out.indexOf(c.expr+' = ')===0?Object.assign({},c,{out:c.out.slice(c.expr.length+3)}):c;};   // the value alone
  Object.keys(bm).forEach(function(k){if(am[k]&&!(named(bm[k])&&named(am[k])))pairs.push([bare(bm[k]),bare(am[k])]);});
  return {pairs:rowsX.concat(pairs),quiet:quiet};}
// REC-297: the same request sent before the change and after it, in commands that print different things: named, not
// compared, and never "no check was made"
function cvLogged(st,v){return st.seen.filter(function(s){return s.n<v.first&&s.args&&s.args.LogpointHits;}).map(function(s){return s.n;});}   // REC-299: values printed without a pause
function cvSameReq(v){var rk=function(c){return String(c.name).replace(/ \+ \d+ more$/,'');},B=v.before.filter(function(c){return c.k==='req'&&c.ok!==false;}),A=v.after.filter(function(c){return c.k==='req'&&c.ok!==false;}),r=null;
  B.slice().sort(function(x,y){return (/background/.test(y.out||'')?0:1)-(/background/.test(x.out||'')?0:1)||y.s.n-x.s.n;}).some(function(b){var a=A.filter(function(x){return rk(x)===rk(b);})[0];if(a)r={name:rk(b),b:b.s.n,a:a.s.n};return a;});
  return r?'<code>'+esc(r.name)+'</code> was sent before the change '+fvStepLink(r.b)+' and after it '+fvStepLink(r.a)+'; the two commands print different things, so the results are not compared here':'';}
// The agent's own verdict: the first lines under its "How to check" heading, marked AGENT
function cvAgent(){var t=String(D&&D.conclusion||''),m=t.match(/^#{1,3}\s*(how to (check|verify)|verif)[^\n]*\n([\s\S]*?)(?=\n#{1,3}\s|(?![\s\S]))/im);
  if(!m)return '';var x=m[3].replace(/```[\s\S]*?```/g,' ').split('\n').filter(function(l){return !/^\s*\|/.test(l);}).join(' ')
    .replace(/[*_`#>]/g,'').replace(/\s+/g,' ').trim();
  return x?(x.length>220?x.slice(0,220)+'…':x):'';}
// Validating, live: what has been done since the first change, in plain words; the running step last
function cvSoFar(v){var n=function(k){return v.sinceFirst.filter(function(c){return c.k===k;}).length;},p=[],pl=function(x,w){return x+' '+w+(x>1?'s':'');};
  if(n('build'))p.push('built after the change');if(n('test'))p.push(pl(n('test'),'test run'));if(n('req'))p.push(pl(n('req'),'request'));
  var pz=v.sinceFirst.filter(function(c){return c.k==='dbg'&&/^Paused/.test(c.name);}).length;if(pz)p.push(pl(pz,'pause')+' in the debugger');
  if(n('launch'))p.push('program started again');
  if(v.running)p.push(esc(v.running.title)+' is running');
  return p.length?p.join(' &#183; '):'nothing checked yet';}
// REC-192 (Ayan, 8 Dec 23:27-23:31): PASSED / FAILED / MIXED are about the agent's own tests, not a verdict on the fix
function resWords(r,upper){var w={PASSED:'The agent\u2019s tests passed after its last change',FAILED:'The agent\u2019s tests failed after its last change',
    REPORTED:'The reported tests passed after the last change',
    MIXED:'Some of the agent\u2019s tests failed after its last change'}[r[0]];
  if(!w)return upper?r[0]:r[0].charAt(0)+r[0].slice(1).toLowerCase();
  if(upper)return {PASSED:'AGENT\u2019S TESTS PASSED',FAILED:'AGENT\u2019S TESTS FAILED',MIXED:'SOME AGENT\u2019S TESTS FAILED',REPORTED:'REPORTED TESTS PASSED'}[r[0]];return w;}
// REC-223: the other checks after the last change, when tests decided the result (only what was recorded)
function cvAlso(v,st){if(!st.fin||!v.testsAfter.length)return '';var q=v.reqAfter.filter(function(c){return c.ok!==false;});if(!q.length)return '';
  return ' &#183; also checked with '+q.length+' request'+(q.length>1?'s':'')+' to the program after the change '+cvLinks(q);}
function cvResBox(v,st){var r=v.res,ag=cvAgent();
  if(v.CE.length&&r&&!(!st.fin&&v.cur==='validate')){var mk={ok:'&#10003;',bad:'&#10007;',warn:'!',info:'&#8505;'}[r[1]]||'';
    return '<div class="cvres r11" style="--rc:'+CV_COL[r[1]]+'"><span class="r11m">'+mk+'</span> <b>'+esc(resWords(r))+(st.fin?'':' <small>so far</small>')+'</b>'
      +'<span class="r11s"> &#183; '+esc(r[2])+cvAlso(v,st)+' &#183; the recorder does not check the fix itself &#183; <a href="#" onclick="return avSet(null,\'cc\')">Conclusion &#8250;</a></span></div>';}
  if(!v.CE.length)return '<div class="cvres" style="background:'+CV_COL.info+'"><b>'+(st.fin?'No code changed':'No code changed yet')+'</b><span>'+(st.fin?'debugging only':'the result appears once the agent changes code and checks it')+'</span></div>';
  if(!st.fin&&v.cur==='validate')return '<div class="cvres glow" style="background:#1d4ed8"><b>Validating…</b><span>so far: '+cvSoFar(v)+'</span></div>';
  return '<div class="cvres" style="background:'+CV_COL[r[1]]+'"><b>'+esc(r[0])+(st.fin?'':' <small>so far</small>')+'</b><span>'+esc(r[2])+'</span>'
    +(ag?'<span class="cvag">The agent says: “'+esc(ag)+'” <span class="tag agent">AGENT</span></span>':'')+'</div>';}
function cvStage(key,num,title,sub,mark,lines,v,st,extra){var cls=v.cur===key?'cur':mark;
  var mk={ok:'✓',warn:'!',bad:'!',todo:'○',cur:'●'}[cls]||'○';
  // the stage's state in words on the right (Ayan, 7 Dec 21:59, from the mockup): Done, Now, Waiting, Check, Failed
  var stt={ok:'Done',cur:'Now',todo:'Waiting',warn:'Check',bad:'Failed'}[cls]||'';
  return '<div class="cvstg '+cls+'"><div class="cvrail"><span class="cvm">'+mk+'</span><span class="cvrl"></span></div><div class="cvc"><div class="cvth"><div class="cvt">'+num+' &#183; '+title
    +(sub?'<small>'+sub+'</small>':'')+'</div>'+(stt?'<span class="cvst">'+(cls==='cur'&&!st.fin?'<i></i>':'')+stt+'</span>':'')+'</div>'+((lines=lines.filter(function(l){return l;})).length?'<ul>'+lines.map(function(l){return '<li>'+l+'</li>';}).join('')+'</ul>':'')+(extra||'')+'</div></div>';}
// REC-162: the agent's model usage, from Claude Code's telemetry (Show Tokens and Cost), when the recording has it
// 0.5.4 (Ayan, 17 Dec 2026): the numbers as Claude Code's /usage shows them (same names, order and rounding: 1.9k,
// 3.2m, cost to 4 decimals), so the recorder and /usage can be read side by side; the old "Input in all" (input, cache
// read and cache write added up) read as far more than /usage's "input" and confused people
function cvNum(n){n=+n||0;return n>=1e6?(n/1e6).toFixed(1)+'m':n>=1e3?(n/1e3).toFixed(1)+'k':String(Math.round(n));}
function cvSplit(u){return cvNum(u.input)+' input, '+cvNum(u.output)+' output, '+cvNum(u.cacheRead)+' cache read, '+cvNum(u.cacheWrite)
  +' cache write ($'+(+u.costUsd).toFixed(4)+')';}
function cvPct(u){var all=(+u.input||0)+(+u.cacheRead||0)+(+u.cacheWrite||0);return all?Math.round(u.cacheRead*100/all):0;}
// Claude Code's /usage counts the requests of the main conversation; its telemetry also reports Claude Code's own small
// helper calls, so the recorder's count can be a little higher
var CV_CALLS='Every model call Claude Code reported for this recording, including its own small helper calls; /usage counts the main conversation only, so its number can be a little lower';
function cvUsageLine(u){return '<span title="'+esc(CV_CALLS)+'">'+u.calls+' model call'+(u.calls===1?'':'s')+' &#183; '+cvSplit(u)+'</span>';}
// REC-170: the numbers as tiles (mockup overview-redesign-live, Ayan 22:14), then /usage's own lines
function cvTiles(u,st){var t=function(l,v,sub,cls,tt){return '<div class="cvtile'+(cls?' '+cls:'')+'"'+(tt?' title="'+esc(tt)+'"':'')+'><div class="cvtl">'+l+'</div><div class="cvtv">'+v+'</div>'+(sub?'<div class="cvts">'+sub+'</div>':'')+'</div>';};
  var rf=M&&M.refusedCount?t('Refused calls',String(M.refusedCount),esc(M.refusedCauses||''),'warn'):'';
  var who=u.models&&u.models.length?u.models.join(', '):'All models';
  return '<div class="cvtiles">'
    +t(st.fin?'Estimated cost':'Estimated cost, so far','$'+(+u.costUsd).toFixed(2),'at API prices; on a Claude subscription, this run counts toward your usage limits instead')/* REC-191 */
    +t('Model calls',String(u.calls),'',null,CV_CALLS)+t('Input',cvNum(u.input))+t('Output',cvNum(u.output))
    +t('Cache read',cvNum(u.cacheRead))+t('Cache write',cvNum(u.cacheWrite))+rf+'</div>'
    +'<div class="cvcc">'+esc(who)+': '+cvSplit(u)+'<br>'+u.calls+' model call'+(u.calls===1?'':'s')+' &#183; '+cvPct(u)+'% of input tokens from cache</div>';}
function cvUsage(st){var u=M&&M.usage;if(!u||!u.calls)return '';st=st||{fin:D&&D.finish!=null};
  var ps=(u.prompts||[]).filter(function(p){return p.calls;});
  return '<div class="cvuse"><div class="cvuh">Tokens and cost <span class="tag obs">OBSERVED</span> <span class="cvus">from Claude Code\u2019s telemetry; the cost is estimated at API prices'
    +(st.fin?'':', so far')+(RPL.on?', for the whole recording':'')+'</span></div>'+cvTiles(u,st)
    +(ps.length>1?'<ul>'+ps.map(function(p){return '<li><span class="cvup">'+esc(p.prompt||'another prompt')+'</span>: '+cvUsageLine(p)+'</li>';}).join('')+'</ul>':'')+'</div>';}
// REC-170 (Ayan, 7 Dec 22:09-22:20): the checks after a change grouped by kind, each with a mark for its outcome
// (✓ passed, ✗ failed, ! passes alone, a spinner while it runs); an IntelliJ test run going on test by test.
var CV_MARK={ok:'&#10003;',bad:'&#10007;',warn:'!',info:'&#9656;',pause:'&#8214;',run:'<span class="cvspin"></span>'};
function cvItem(m,what,out,links,sub,cls,cmd,n){return '<div class="cvck '+m+(cls?' '+cls:'')+'"'+(n?' onclick="if(!event.target.closest(\'a,summary\'))fvGo('+n+')" title="Step '+n+' in the Timeline"':'')
  +'><span class="cvkm">'+CV_MARK[m]+'</span><span class="cvkt">'+what
  +(out?' &#183; <b>'+out+'</b>':'')+(sub?'<span class="cvks">'+sub+'</span>':'')+(cmd?'<code class="cvcmd">'+esc(cmd)+'</code>':'')+'</span><span class="cvkl">'+(links||'')+'</span></div>';}
// every test of a finished run, folded: the test-by-test lines of its step (REC-170, REC-173)
function cvTestList(s){var rows=[];(s.reader||[]).forEach(function(l){var m;l=String(l);
    if((m=l.match(/^Failed: (.+?)(: (.*))?$/)))rows.push(['bad',m[1],m[3]||'']);else if((m=l.match(/^Passed: (.+?)( \((.+)\))?$/)))rows.push(['ok',m[1],m[3]||'']);
    else if((m=l.match(/^Skipped: (.+?)( \((.+)\))?$/)))rows.push(['info',m[1],'skipped']);});
  if(!rows.length)return '';
  return '<details class="cvtd"><summary>Show the '+rows.length+' test'+(rows.length>1?'s':'')+'</summary><div class="cvtests">'+rows.map(function(r){return '<div class="cvtr '+r[0]+'"><span class="cvtm">'+CV_MARK[r[0]]+'</span><span>'+esc(r[1])+'</span><span class="cvtt">'+esc(r[2])+'</span></div>';}).join('')+'</div></details>';}
var CV_GSUB={'Build':'the project compiled with the change','Tests':'test runs after the change','Program and requests':'the program started again, and the requests sent to it',
  'Debugger':'pauses in the debugger after the change, to see the fixed code at work'};
function cvGroup(t,items,empty){return items.length||empty?'<div class="cvgh">'+t+(CV_GSUB[t]?' <span class="cvgs">'+CV_GSUB[t]+'</span>':'')+'</div>'+(items.length?items.join(''):'<div class="cvge">'+empty+'</div>'):'';}
// the tests of a run going on, from its progress lines (TestResults.progress): the running one, failed, passed
function cvLiveTests(s,st){var L=(s.reader||[]).map(String),head=L[0]||'',run=null,rows=[];
  L.forEach(function(l){var m;if((m=l.match(/^Running: (.+)$/)))run=m[1];
    else if((m=l.match(/^Failed: (.+?)(: (.*))?$/)))rows.push(['bad',m[1],m[3]||'']);
    else if((m=l.match(/^Passed: (.+?)( \((.+)\))?$/)))rows.push(['ok',m[1],m[3]||'']);
    else if((m=l.match(/^Skipped: (.+)$/)))rows.push(['info',m[1],'skipped']);});
  var c=head.match(/^(\d+) done so far: (\d+) passed, (\d+) failed/),done=c?+c[1]:0,f=c?+c[3]:0,p=c?+c[2]:0;
  var name=s.title.replace(/^IntelliJ test run: /,'');
  var list=(run?'<div class="cvtr run"><span class="cvtm">'+CV_MARK.run+'</span><span>'+esc(run)+'</span><span class="cvtt">running</span></div>':'')
    +rows.map(function(r){return '<div class="cvtr '+r[0]+'"><span class="cvtm">'+CV_MARK[r[0]]+'</span><span>'+esc(r[1])+'</span><span class="cvtt">'+esc(r[2])+'</span></div>';}).join('');
  return cvItem('run',esc(name),'running '+dur(Math.max(0,st.T-s.start))+' &#183; '+done+' done &#183; '+p+' passed'+(f?', '+f+' failed':''),fvStepLink(s.n),
      'test by test, as IntelliJ runs them','cvnow '+(f?'hasbad':''))+(list?'<div class="cvtests">'+list+'</div>':'');}
function cvGroups(checks,v,st,live){
  var suiteFailed=[];checks.forEach(function(c){if(c.k==='test'&&c.fn&&!c.ctrl)c.fn.forEach(function(n){suiteFailed.push(n.replace(/\(\)$/,''));});});
  var prep=v.files.filter(function(f){return f.prep||f.test;}).map(function(f){return String(f.file).replace(/\.(java|kt)$/,'');});
  var build=[],tests=[],prog=[],dbg=[],pz=[],vals=0;
  checks.forEach(function(c){var L=cvLinks([c]);
    if(c.k==='build')build.push(cvItem(c.ok?'ok':'bad','Built after the change',c.ok?'done':esc(c.out||'failed'),L,'','','',c.s.n));
    else if(c.k==='test'){var alone=c.ok&&suiteFailed.some(function(n){return n===c.name||n.indexOf(c.name)===0||c.name.indexOf(n)===0;})&&!(c.fn&&c.fn.length),
        sub=alone?'passes alone, fails only in the whole suite':!c.ok&&c.fn&&c.fn.length?'failed: '+esc(c.fn.join(', ')):prep.indexOf(c.name)>=0?'the regression test':'';
      tests.push(cvItem(c.clean?'info':alone||c.ctrlWarn?'warn':c.ok?'ok':'bad',esc(c.name),esc(String(c.out||'').replace(/ · failed: .*$/,'').replace(/, 0 failed$/,'')),L,sub,'',c.cmd,c.s.n)+cvTestList(c.s));}
    else if(c.k==='notest')tests.push(cvItem('info',esc(c.name),esc(c.out),L,'','',c.cmd,c.s.n));
    else if(c.k==='req')prog.push(cvItem(c.ok===false?'bad':/background/.test(c.out||'')?'info':'ok',esc(c.name),esc(c.out||''),L,'','','',c.s.n));
    else if(c.k==='launch')prog.push(cvItem('info',esc(c.name),esc(c.out||''),L,'','','',c.s.n));
    else if(c.k==='dbg'){if(/^Paused/.test(c.name))pz.push(c);else vals++;}});
  if(pz.length){var by={},order=[];pz.forEach(function(c){var w=c.name.replace(/^Paused at /,'')+(c.from?', called from '+c.from:'');if(!(w in by)){by[w]=0;order.push(w);}by[w]++;});
    dbg.push(cvItem('pause',pz.length+' pause'+(pz.length>1?'s':''),esc(order.map(function(w){return w+(by[w]>1?' ×'+by[w]:'');}).join(', ')),cvLinks(pz),'','','',pz[0].s.n));}
  if(vals)dbg.push(cvItem('info',vals+' value'+(vals>1?'s':'')+' read in the debugger','',''));
  var run=live&&!st.fin?v.running:null;
  // an IntelliJ test run going on shows test by test, also while the agent does something else meanwhile
  if(live&&!st.fin)(st.seen||[]).forEach(function(x){if(!st.done(x)&&/^IntelliJ test run: /.test(x.title))tests.push(cvLiveTests(x,st));});
  if(run&&!/^IntelliJ test run: /.test(run.title)){
    (/^(Debug session|IntelliJ launch|Start debugging)/.test(run.title)?prog:/^xdebug_|Paused|Resum|Evaluat|breakpoint/i.test(run.title+' '+(run.tool||''))?dbg:tests)
      .push(cvItem('run',esc(isShell(run)?cvCmdName(cvShellCmd(run)):run.title),'running '+dur(Math.max(0,st.T-run.start)),fvStepLink(run.n),'','cvnow',isShell(run)?cvCmd(cvShellCmd(run)):'',run.n));}
  var w=live&&!st.fin;
  return cvGroup('Build',build)+cvGroup('Tests',tests,w?'no test run yet after the change':'')+cvGroup('Program and requests',prog,w?'the program has not been started again, and no request sent, since the change':'')
    +cvGroup('Debugger',dbg,w?'the agent has not paused in the debugger since the change':'');}
// REC-170: the fix in attempts: a new attempt starts with an edit made after something checked the one before it
function cvAttempts(v){var A=[],cur=null,checks=v.sinceFirst.filter(function(c){return c.k!=='build'&&c.k!=='notest';});
  v.CE.forEach(function(e){var checkedSince=cur&&checks.some(function(c){return c.s.n>cur.lastEdit&&c.s.n<e.n;});
    if(!cur||checkedSince){cur={edits:[],lastEdit:e.n};A.push(cur);}cur.edits.push(e);cur.lastEdit=e.n;});
  A.forEach(function(a,i){var from=a.edits[0].n,to=i+1<A.length?A[i+1].edits[0].n:Infinity;
    a.checks=v.checks.filter(function(c){return c.s.n>from&&c.s.n<to;});});
  return A;}
function cvAttemptHTML(a,i,last,v,st){var tests=a.checks.filter(function(c){return c.k==='test'&&!c.ctrl;}),other=a.checks.filter(function(c){return c.k!=='build';});
  var stt=last&&!st.fin&&v.cur!=='result'?['cur','Now']:!other.length?['warn','Not checked']:tests.length?(tests.every(function(c){return c.ok;})?['ok','Passed']:['bad','Tests failed']):['info','Checked'];
  var byFile={},files=[];a.edits.forEach(function(e){var f=e.file;if(!(f in byFile)){byFile[f]=[];files.push(f);}byFile[f].push(e);});
  var ch=files.map(function(f){return cvItem('info','<b>'+esc(f)+'</b>',byFile[f].length+' edit'+(byFile[f].length>1?'s':''),cvLinks(byFile[f]));}).join('');
  return '<div class="cvatt '+stt[0]+'"><div class="cvath"><b>Attempt '+(i+1)+'</b><span class="cvst">'+(stt[0]==='cur'?'<i></i>':'')+stt[1]+'</span></div>'
    +'<div class="cvgh">'+(i?'Changed again':'Changed')+'</div>'+ch+(cvGroups(a.checks,v,st,last)||'<div class="cvge">nothing checked after this change</div>')+'</div>';}
function ovHTML(st){CV_OV=true;try{return ovHTML0(st);}finally{CV_OV=false;}}
function ovHTML0(st){var v=cvState(st);if(!v)return '';var A=esc(agT()),run=v.running,
    runLine=run&&!st.fin?'<span class="cvnow"><span class="cvspin"></span>'+esc(isShell(run)?cvCmdName(cvShellCmd(run)):run.title)+' &#183; running '+dur(Math.max(0,st.T-run.start))+' '+fvStepLink(run.n)
      +(isShell(run)?'<code class="cvcmd">'+esc(cvCmd(cvShellCmd(run)))+'</code>':'')+'</span>':'';
  var rep=v.before.filter(function(c){return c.k==='req'||c.k==='test'&&c.s.n<v.fp;}),
    late=v.before.filter(function(c){return c.k==='test'&&c.s.n>v.fp;}),
    repMark=!rep.length?'todo':rep.some(function(c){return c.k==='req'||!c.ok;})?'ok':'warn';
  var repSeen=[];   // reproduced without a request or test of its own: by the regression test, or by reaching the pause
  var cause=v.before.filter(function(c){return c.k==='dbg';}),pauses=cause.filter(function(c){return /^Paused/.test(c.name);}),vals=cause.length-pauses.length;
  // REC-257: the program's own output before the change shows the problem as you reported it
  var outB=v.outB.length?v.outB[v.outB.length-1]:null;
  if(outB){repMark='ok';repSeen.push('<b>'+esc(outB.prog)+'</b> ran before the change and its output was read '+fvStepLink(outB.n));}
  if(!rep.length&&late.some(function(c){return !c.ok;})){repMark='ok';
    // a test the agent did not write is the reported one
    var own=v.files.filter(function(f){return f.test;}).map(function(f){return String(f.file).replace(/\.(java|kt)$/,'');}),rp=late.some(function(c){return !c.ok&&(c.fn||[]).some(function(n){return /\./.test(n)&&own.indexOf(n.split('.')[0])<0;});});
    repSeen.push(rp?'Seen failing before the change (under Change the code)':'Seen failing in the regression test, before the change (under Change the code)');}
  else if(!rep.length&&!outB&&pauses.length){repMark='ok';repSeen.push('Reached in the debugger (under Find the cause)');}
  var causeLines=[];if(pauses.length){var pby={},pord=[];pauses.forEach(function(c){var w=c.name.replace(/^Paused at /,'')+(c.from?', called from '+c.from:'');if(!(w in pby)){pby[w]=0;pord.push(w);}pby[w]++;});
    causeLines.push(pauses.length+' pause'+(pauses.length>1?'s':'')+' &#183; '+esc(pord.map(function(w){return w+(pby[w]>1?' \u00d7'+pby[w]:'');}).join(', '))+' '+cvLinks(pauses));}if(vals)causeLines.push(vals+' value'+(vals>1?'s':'')+' read in the debugger');var lpB=cvLogged(st,v);if(lpB.length)causeLines.push('Values printed by logpoints, without a pause '+fvSteps(lpB));
  if(!cause.length&&!lpB.length&&v.CE.length)causeLines.push('No debugger use in this recording before the change');
  var prepLines=v.files.filter(function(f){return f.prep;}).map(function(f){return 'Wrote the test <b>'+esc(f.file)+'</b> first, to see the problem fail '+cvLinks(f.entries);});
  var lateLines=v.files.filter(function(f){return f.late;}).map(function(f){return (/\.(java|kt)$/.test(f.file)?'Wrote the regression test <b>'+esc(f.file)+'</b> first, to see it fail before the change ':'Wrote test data: <b>'+esc(f.file)+'</b> ')+cvLinks(f.entries);})
    .concat(late.map(function(c){return '<span class="cvold">before the change:</span> '+cvLine(c);}));
  var chLines=v.files.filter(function(f){return !f.prep&&!f.late;}).map(function(f){return '<b>'+esc(f.file)+'</b> '+(f.test?'TEST':'CODE')+' &#183; '+(f.net&&f.net.isNew?'new file':f.entries.length+' edit'+(f.entries.length>1?'s':''))
    +(f.ops?' &#183; +'+f.add+' −'+f.del:'')+' '+cvLinks(f.entries);});
  var groups=cvGroups(v.sinceFirst,v,st,v.cur==='validate'),att=v.CE.length?cvAttempts(v):[];
  var r=v.res,box=cvResBox(v,st),det='<div class="cvmore"><a href="#" onclick="return avSet(null,\'cv\')">Details: Changes &amp; validation ›</a></div>';
  var stages=cvStage('repro',1,'Reproduce','the problem seen before any change',repMark,prepLines.concat(rep.slice(0,6).map(cvLine)).concat(repSeen).concat(v.cur==='repro'?[runLine]:[]),v,st)
    +cvStage('cause',2,'Find the cause','the debugger',cause.length||lpB.length?'ok':'todo',causeLines.concat(v.cur==='cause'?[runLine]:[]),v,st)
    +(att.length>1
      // two or more attempts: one stage, an attempt box each, in order (Ayan, 7 Dec 22:04)
      ?cvStage(v.cur==='change'||v.cur==='validate'?'change':'fix',3,'Fix and validate',att.length+' attempts: each change, then its checks',
          v.cur==='change'||v.cur==='validate'?'cur':r[1]==='ok'?'ok':r[1]==='info'?'warn':r[1],lateLines,
          Object.assign({},v,{cur:v.cur==='validate'?'change':v.cur}),st,att.map(function(a,i){return cvAttemptHTML(a,i,i===att.length-1,v,st);}).join('')+det)
        +(st.fin||(v.cur!=='validate'&&v.cur!=='change')?cvStage('result',4,'Result: '+esc(resWords(r).replace(/^The a/,'the a').replace(/^Some/,'some')),'from the recorded test results',r[1]==='info'?'warn':r[1],[esc(r[2])],v,st)
          :cvStage('result',4,'Result','after the last attempt\u2019s checks','todo',[],v,st))
      :cvStage('change',3,'Change the code','what the '+A+' changed',v.CE.length?'ok':'todo',
        lateLines.concat(v.CE.length?chLines:[st.fin?'No code changed':'No code changed yet']).concat(v.cur==='change'?[runLine]:[]),v,st,v.CE.length?det:'')
      +(v.CE.length?cvStage('validate',4,'Validate','checks after the change',r[1]==='ok'?'ok':r[1]==='info'?'warn':r[1],
          groups?[]:[v.other.length?'No test result recognized in '+fvSteps(v.other):'Nothing checked after the change'],v,st,(groups?'<div class="cvgroups">'+groups+'</div>':'')+det)
        +(st.fin||v.cur!=='validate'?cvStage('result',5,'Result: '+esc(resWords(r).replace(/^The a/,'the a').replace(/^Some/,'some')),'from the recorded test results',r[1]==='info'?'warn':r[1],[esc(r[2])],v,st)
          :cvStage('result',5,'Result','after the checks','todo',[],v,st))
        :cvStage('validate',4,'Validate','nothing to validate','todo',[],v,st)));
  var head='<div class="phd" onclick="ovFolded=!ovFolded;draw(window.__T)" title="Click to fold or open"><span class="fold">&#9662;</span><b>Overview</b><span class="secsub">what happened to the problem, step by step, from the recording</span>';
  if(ovFolded){var mk={ok:'&#10003;',cur:'&#9679;',todo:'&#9675;',warn:'!',bad:'&#10007;'},marks=[];stages.replace(/class="cvstg (\w+)"/g,function(_,c){marks.push('<span class="ovm '+c+'">'+(mk[c]||'&#9675;')+'</span>');return _;});
    var where=!v.CE.length?(st.fin?'No code changed':'No code changed yet'):!st.fin&&v.cur==='validate'?'Validating\u2026':esc(resWords(r));
    return head+'<span class="p1sum ovsum">'+marks.join(' ')+' &#183; '+where+'</span></div>';}
  return head+'</div><div class="cvbody">'+ovStory(v,st)+preBreakpoints()+box+lrBar(st)+stages+'<h3 class="cvh">Run details</h3>'+ovTop(st)+'</div>';}
// REC-266 (Ayan, 27 Dec 2026 00:26: does each tab explain itself?): the Overview begins with what a newcomer asks first:
// the problem in your words, the cause and the change as the agent says them, and what the recording shows of the same
// check before and after. Only what the recording and the answer hold already; the run's details and cost come last.
function ovFirst(t,max){t=String(t||'').replace(/\s*\n\s*/g,' ').trim();if(t.length<=max)return t;var c=t.slice(0,max),e=Math.max(c.lastIndexOf('. '),c.lastIndexOf('? '),c.lastIndexOf('! '));
  return e>max*0.4?c.slice(0,e+1):c.replace(/\s+\S*$/,'')+'\u2026';}
// REC-275: the problem alone: a sentence that only tells the agent what to do is left out (the whole prompt is in its tooltip
// and in the Prompt tab), what is expected of the program stays. Too little left: the prompt as it is.
function ovProblem(q){var S=q.replace(/\s*\n\s*/g,' ').match(/[^.!?]+(?:[.!?]+(?=\s|$)|[.!?]+(?=\S)[^.!?]*)*[.!?]*\s*/g)||[q],
    k=S.filter(function(x){return !/^\s*(?:(?:so|now|and|then|please|also|finally)[\s,]+)*(?:(?:can|could|would|will) you\b|debug\b|use (?:an? |the )|fix (?:it|this|the)\b|find (?:out|the)\b|show me\b|don'?t (?:change|modify|touch|fix)\b|do not (?:change|modify|touch|fix)\b|explain\b|verify\b|make sure\b)/i.test(x);}).join('').trim();
  return k.length>=40?k:q;}
function ovCause(t){var p=fvParts(t),x=p?p.cause:String(t||''),m=x.match(/(?:\*\*|__)?in short(?:\*\*|__)?\s*:?\s*(?:\*\*|__)?\s*:?\s*([\s\S]*?)(?=\n\s*\n|\n\s*(?:\d+[.)]\s*|[-*]\s+)?(?:\*\*|__)?\s*(?:starts at|deciding value|what happened)\b|(?![\s\S]))/i);
  if(m&&m[1].trim())return ovFirst(m[1],520);
  var q=x.split(/\n\s*\n/).map(function(s){return s.trim();}).filter(function(s){return s&&!/^(#|\||```|[-*]\s)/.test(s);})[0]||'';return ovFirst(q,520);}
function ovStory(v,st){var A=esc(agT()),OB='<span class="tag obs">OBSERVED</span>',AG='<span class="tag agent">AGENT</span>',ans=!!D.conclusion&&(st.fin||st.seen.some(function(s){var m=msgOf(s);return m&&m.claude&&!m.permission&&!m.interim&&!m.failed;})),
    row=function(k,label,tag,body){return '<div class="ovs '+k+'"><div class="ovsl">'+label+'</div><div class="ovsb">'+body+(tag?' '+tag:'')+'</div></div>';},wait='<span class="ovsw">'+(st.fin?'not in this recording':'not known yet')+'</span>',h='';
  var q=String(D.request||'').trim(),q1=ovFirst(ovProblem(q),420);
  if(q)h+=row('q','Problem','','<span'+(q1.length<q.length?' title="'+esc(q)+'"':'')+'>'+esc(q1)+'</span> <span class="tag you">YOU</span>');
  var c=ans?ovCause(D.conclusion):'';h+=row('c','Cause',c?AG:'',c?mdInline(c):wait);
  if(v.CE.length){var p=ans?fvParts(D.conclusion):null,S=p?fvSets(p.fix).sets:[],at=p?new RegExp(FV_REF.source).exec((String(p.cause).match(PV_AT)||[''])[0]):null,cand=v.files.filter(function(x){return !x.test&&x.ops;}),
      // the file where it starts, if the agent changed that one; the lines that only import something are left out here
      f=cand.filter(function(x){return at&&x.file===at[2].split('/').pop();})[0]||cand[0]||v.files.filter(function(x){return x.ops;})[0],
      ops=f?f.ops.map(function(o){return o[0]!=='='&&/^\s*import /.test(o[1])?['=',o[1],o[2]]:o;}):[],
      n=f?ops.filter(function(o){return o[0]!=='=';}).length:0,
      small=f&&n&&n<=8?'<div class="ovsd"><code>'+esc(f.file)+'</code> '+OB+cvHunks(ops)+(v.files.length>1?'<div class="cvnote">'+v.files.length+' files changed: <a href="#" onclick="return avSet(null,\'cv\')">Changes &amp; Validation &#8250;</a></div>':'')+'</div>'
        :'<div class="ovsd">'+v.files.map(function(x){return '<code>'+esc(x.file)+'</code>'+(x.ops?' +'+x.add+' \u2212'+x.del:'');}).join(', ')+' '+OB+' <a href="#" onclick="return avSet(null,\'cv\')">Changes &amp; Validation &#8250;</a></div>';
    h+=row('f','Change','',(S.length?fvSetHtml(S[0],{})+AG:'')+small);
    var R=cvPairs(v).pairs.filter(function(x){return x[0].out!==x[1].out;}).slice(0,4);
    h+=row('p','Before and after',R.length?OB:'',R.length?'<table class="ovst">'+R.map(function(x){return '<tr><td>'+esc(x[0].name.replace(/([a-z0-9])(?=[A-Z])/g,'$1\u200b'))+'</td><td class="b">'+esc(x[0].out)+'</td><td class="ar">&#8594;</td><td class="a">'+esc(x[1].out)+'</td></tr>';}).join('')+'</table>'
      :'<span class="ovsw">'+(st.fin?cvSameReq(v)||'no check was made both before the change and after it':'not checked yet')+'</span>');}
  return '<div class="ovstory">'+h+'</div>';}
// REC-189 (Ayan, 8 Dec 23:10-23:31): the agent's and the run's details at the top of the Overview, kept apart: Agent (as
// the agent reported it) and Run (observed), then the notes that explain what follows (REC-188 router mode with refused
// calls, REC-190 breakpoints already set), then the tokens and cost tiles (REC-191 label; only with Show Tokens and Cost)
function ovTop(st){if(!isIJ()||!D)return '';var a=agentName(),u=M&&M.usage,models=u&&u.models&&u.models.length?u.models.join(', '):D.agent.model||'';
  var sk=skillLine().replace(/^<div class="arec"><span class="tag obs">OBSERVED<\/span> <b>Debugging skill:<\/b> /,'').replace(/<\/div>$/,'');
  // 0.5.4 (Ayan, 17 Dec 2026): IntelliJ's MCP mode (direct / router) is no longer shown in the Overview; the model
  // keeps it (mcpMode) for diagnosis only
  var run=[models?'model '+esc(models):'',sk?'skill '+sk:'',u&&u.calls?u.calls+' model call'+(u.calls===1?'':'s'):'',
    M&&M.refusedCount?M.refusedCount+' refused call'+(M.refusedCount===1?'':'s'):''].filter(Boolean).join(' &#183; ');
  var ag=[a.name?esc(a.name+(a.ver?' '+a.ver:'')):'',D.agent.effort?'effort '+esc(D.agent.effort):''].filter(Boolean).join(' &#183; ');
  // REC-190's callout about breakpoints that were already set stands under the story (Ayan 9 Dec 01:31-01:34, option A, blue)
  return '<div class="ovtop">'+(ag?'<div class="ovln"><span class="ovlab">Agent</span>'+ag+' <span class="ovtg">AS REPORTED</span></div>':'')
    +(run?'<div class="ovln"><span class="ovlab">Run</span>'+run+' <span class="ovtg">OBSERVED</span></div>':'')
    +(u&&u.calls?cvTiles(u,st||{fin:D.finish!=null})+cvPrompts(u):'')+'</div>';}
// The tokens per prompt when there was more than one prompt (as in cvUsage)
function cvPrompts(u){var ps=(u.prompts||[]).filter(function(p){return p.calls;});
  return ps.length>1?'<ul class="ovps">'+ps.map(function(p){return '<li><span class="cvup">'+esc(p.prompt||'another prompt')+'</span>: '+cvUsageLine(p)+'</li>';}).join('')+'</ul>':'';}
// REC-190 (Ayan, 8 Dec 23:50, wording A): breakpoints that were set before the prompt, not by the agent: which, whether
// the agent paused at them (same class and line) and whether they changed (IntelliJ's breakpoint events for that place)
function preStart(){if(!D||!D.steps)return null;for(var i=0;i<D.steps.length;i++){var s=D.steps[i];
  var m=/^Breakpoints at start: (\d+) active/.exec(s.title||'');if(m)return +m[1]>0?s:null;}return null;}
function preBreakpoints(){if(!isIJ())return '';var s0=preStart();if(!s0)return '';
  var bps=(s0.reader||[]).map(function(l){var m=/^Line: ([^\s:]+\.\w+):(\d+)(\s+if\s+.*)?$/.exec(l);return m&&!/\(disabled\)\s*$/.test(l)?{file:m[1],line:m[2],cond:!!m[3]}:null;}).filter(Boolean);
  if(!bps.length)return '';var A=esc(agT());
  var where=function(b){return b.file+':'+b.line;},cls=function(b){return b.file.replace(/\.\w+$/,'');};
  // the agent's own breakpoint at the same place: pauses after it are not counted as the old one's (Ayan 9 Dec 01:31, 8×)
  var rows=bps.map(function(b){var own=null,n=0,ch=false;
    D.steps.forEach(function(s){var t=s.title||'';if(own==null&&s.n>s0.n&&s.kind==='BREAKPOINT'&&/^(Set breakpoint|Breakpoint added)/.test(t)&&t.indexOf(where(b))>=0)own=s.start;});
    D.steps.forEach(function(s){var t=s.title||'',p=/^Paused at ([\w$]+)\.[\w$<>]+:(\d+)/.exec(t);
      if(p&&p[1].split('$')[0]===cls(b)&&p[2]===b.line&&(own==null||s.start<own))n++;
      if(s.n>s0.n&&s.kind==='BREAKPOINT'&&/^Breakpoint (changed|removed)/.test(t)&&t.indexOf(where(b))>=0&&(own==null||s.start<own))ch=true;});
    var did=[n?'paused there <span class="r4n">'+n+'&#215;</span>':'',ch?'changed it':'',own!=null?'later set its own breakpoint there':''].filter(Boolean);
    return '<li><code>'+esc(where(b))+'</code>'+(b.cond?' <span class="r4m">with a condition</span>':'')
      +' &#8212; '+(did.length?'the '+A+' '+did.join(', '):'the '+A+' did not pause there')+'</li>';});
  return '<div class="r4c"><div class="r4h"><span class="r4i">!</span>'+bps.length+' breakpoint'+(bps.length>1?'s were':' was')+' already set before your prompt, not by the '+A+'</div>'
    +'<ul>'+rows.join('')+'</ul><div class="r4tip">Breakpoints you leave behind can steer what the '+A+' finds. Remove them before a run you want to compare.</div></div>';}
function preTag(s){return isIJ()&&preStart()===s?' <span class="r4t" title="Set before the prompt: they can steer what the agent finds">ALREADY SET &#183; not by the agent</span>':'';}
function cvHTML(st){var v=cvState(st);
  // REC-295: in Tabs the tab is always there, and says that no code was changed
  if(v&&!v.CE.length&&avOn)return '<div class="phd"><b>Changes &amp; Validation</b><span class="secsub">what the '+esc(agT())+' changed and how the change was checked, from the recording</span></div><div class="cvbody">'
    +'<div class="cvres" style="background:'+CV_COL.info+'"><b>'+(st.fin?'No code changed':'No code changed yet')+'</b><span>'+(st.fin?'debugging only: this recording holds no change to a source file by the '+esc(agT())+', so there is nothing to validate':'the change and its checks appear here once the '+esc(agT())+' changes code')+'</span></div></div>';
  if(!v||!v.CE.length)return '';var r=v.res,A=esc(agT());
  var chk=function(m,text){return '<li class="cvk '+m+'"><span class="cvkm">'+{ok:'✓',warn:'!',todo:'○'}[m]+'</span>'+text+'</li>';};
  var testsB=v.before.filter(function(c){return c.k==='test'&&!c.ctrl;}),failB=testsB.filter(function(c){return !c.ok;}),heldB=v.before.filter(function(c){return c.k==='notest'&&c.held;}),outB=v.outB.length?v.outB[v.outB.length-1]:null,reqB=v.before.filter(function(c){return c.k==='req';}),
    pausesB=v.before.filter(function(c){return c.k==='dbg';}),builds=v.after.filter(function(c){return c.k==='build';}),
    // REC-231: the same request, whatever else its command sent (" + N more")
    keys={};var rk=function(c){return String(c.name).replace(/ \+ \d+ more$/,'');};reqB.forEach(function(c){keys[rk(c)]=1;});var sent=v.reqAfter.filter(function(c){return c.ok!==false;}),again=sent.filter(function(c){return keys[rk(c)];});
  var lpB=cvLogged(st,v);
  var list='<ul class="cvlist">'
    +chk(failB.length||reqB.length||outB||pausesB.length?'ok':'todo','Problem reproduced before the change'+([].concat(outB?['<b>'+esc(outB.prog)+'</b> ran, output read '+fvStepLink(outB.n)]:[],failB.concat(reqB).slice(0,4).map(cvLine)).join(' &#183; ')||(pausesB.length?'reached in the debugger '+cvLinks(pausesB):'')).replace(/^(?=.)/,': '))
    +(heldB.length?chk('todo','Not counted: '+heldB.map(cvLine).join(' &#183; ')):'')
    +chk(pausesB.length||lpB.length?'ok':'todo','Cause seen in the debugger'+(pausesB.length?' '+cvLinks(pausesB):lpB.length?'':': not in this recording')+(lpB.length?' &#183; logpoints '+fvSteps(lpB):''))
    +chk(testsB.some(function(c){return !c.ok;})?'ok':'todo','A test failed before the change'+(testsB.filter(function(c){return !c.ok;}).length?': '+testsB.filter(function(c){return !c.ok;}).map(cvLine).join(' &#183; '):''))
    +chk('ok','Code changed: '+v.files.map(function(f){return esc(f.file);}).join(', ')+' '+cvLinks(v.E))
    +chk(builds.length?'ok':'todo','Built after the last change'+(builds.length?' '+cvLinks(builds):''))
    +chk(v.launchedAfter?'ok':v.launchedBefore&&!v.testsAfter.length?'warn':'todo',v.launchedAfter?'Program started again after the change '+cvLinks(v.after.filter(function(c){return c.k==='launch';}))
      :v.launchedBefore?'The program started before the change was not started again'+(v.testsAfter.length?'; the tests ran the changed code':''):'No program started apart from the tests')
    +chk(v.testsAfter.length?(r&&(r[0]==='PASSED'||r[0]==='REPORTED'&&r[1]==='ok')?'ok':'warn'):'todo','Tests after the last change'+(v.testsAfter.length?': '+v.testsAfter.map(cvLine).join(' &#183; '):v.other.length?': no test result recognized in '+fvSteps(v.other):': none'))
    +(v.ctrlAfter.length?chk(v.ctrlAfter.some(function(c){return c.ctrlWarn;})?'warn':'ok','Ran without the fix: '+v.ctrlAfter.map(cvLine).join(' &#183; ')):'')
    +chk(sent.length?'ok':v.reqAfter.length?'warn':'todo',again.length?'The reported problem checked again: '+again.map(cvLine).join(' &#183; '):v.reqAfter.length?(sent.length?'Requests after the change: ':'Requests after the change, none answered: ')+(sent.length?sent:v.reqAfter).slice(0,4).map(cvLine).join(' &#183; '):'No request sent after the change')
    +chk(v.dbgAfter.length?'ok':'todo','Debugger after the change'+(v.dbgAfter.length?' '+cvLinks(v.dbgAfter):': not used'))+'</ul>';
  var files=v.files.filter(function(f){return !f.test;}).concat(v.files.filter(function(f){return f.test;})).map(function(f){var h='<div class="cvf"><div class="cvfh"><code>'+esc(f.file)+'</code> <span class="cvtag">'+(f.test?'TEST':'CODE')+'</span> by the '+A
      +' &#183; '+(f.net&&f.net.isNew?'new file':f.entries.length+' edit'+(f.entries.length>1?'s':''))+(f.ops?' &#183; <span class="cvp">+'+f.add+'</span> <span class="cvm2">−'+f.del+'</span>':'')+' '+cvLinks(f.entries)+'</div>';
    if(f.ops)return h+'<div class="cvnote">One net change: the file before the first edit compared with it after the last</div>'+cvHunks(f.ops)+'</div>';
    if(f.entries.every(function(e){return e.shell;}))return h+'<div class="fvmiss">Written by a shell command: its text is in the step. The lines before were not recorded, so the net change is not shown.</div></div>';
    return h+'<div class="fvmiss">The net change could not be worked out from the recording (an edit was cut or made another way); each change is in the Conclusion.</div></div>';}).join('');
  // the same check before the change and after the last one, side by side, not judged
  var PR=cvPairs(v),pairs=PR.pairs,quiet=PR.quiet;
  var ba=pairs.length?'<table class="cvtab"><tr><th>Check</th><th>Before the change</th><th>After the last change</th><th></th></tr>'+pairs.map(function(p){var same=p[0].out===p[1].out;
      return '<tr><td>'+esc(p[0].name)+'</td><td>'+esc(p[0].out)+' '+fvStepLink(p[0].s.n)+'</td><td>'+esc(p[1].out)+' '+fvStepLink(p[1].s.n)+'</td><td class="'+(same?'cvsame':'cvdiffers')+'">'+(same?'same':'differs')+'</td></tr>';}).join('')+'</table>'+(quiet?'<div class="cvnote">'+quiet+' more test'+(quiet>1?'s':'')+' passed before the change and after it.</div>':'')
    :'<div class="fvmiss">'+(cvSameReq(v)||'No check was made both before the change and after it in this recording')+'.</div>';
  var every=v.sinceFirst.length?'<table class="cvtab"><tr><th>Step</th><th>Time</th><th>Kind</th><th>Check</th><th>Outcome</th></tr>'+v.sinceFirst.map(function(c){
      return '<tr'+(c.s.n<v.last?' class="cvoldr"':'')+'><td>'+fvStepLink(c.s.n)+'</td><td>'+clk(c.s.start)+'</td><td>'+{test:'TEST',notest:'TEST',req:'REQUEST',dbg:'DEBUGGER',build:'BUILD',launch:'START'}[c.k]
        +'</td><td>'+esc(c.name)+(c.s.n<v.last?' <span class="cvold">before the last change</span>':'')+(c.cmd?'<code class="cvcmd">'+esc(c.cmd)+'</code>':'')+'</td><td>'+esc(c.out)+(cvWhy(c)?'<div class="cvwhy">'+esc(cvWhy(c))+'</div>':'')+'</td></tr>';}).join('')+'</table>'
    :v.other.length?'<div class="fvmiss">No check was recognized after the change. Commands the '+A+' ran: '+fvSteps(v.other)+'</div>':'<div class="fvmiss">Nothing was checked after the change.</div>';
  if(cvFolded&&!avOn)return '<div class="phd" onclick="cvFolded=false;draw(window.__T)" title="Click to open"><span class="fold">&#9662;</span><b>Changes &amp; Validation</b><span class="secsub">the recorded change per file, line by line, and the same check before and after</span><span class="p1sum">'+esc(r[0])+'</span></div>';
  return '<div class="phd"'+(avOn?'':' onclick="cvFolded=true;draw(window.__T)" title="Click to fold"')+'>'+(avOn?'':'<span class="fold">&#9662;</span>')+'<b>Changes &amp; Validation</b><span class="secsub">what the '+A+' changed and how the change was checked, from the recording</span></div><div class="cvbody">'
    +cvResBox(v,st)+'<h3 class="cvh">1 &#183; How the change was validated</h3>'+list+'<h3 class="cvh">2 &#183; What changed</h3>'+files
    +'<h3 class="cvh">3 &#183; The reported problem, before and after</h3>'+ba+'<h3 class="cvh">4 &#183; Every check after the change</h3>'+every+'</div>';}
// ---------- REC-234 (0.5.15; Ayan, 25 Dec 21:52-22:16, design claude/conclusion-picture-design.md): a picture of what
// happened, in the Conclusion under the opening lines. The agent draws nothing: the picture is made from the text its
// "Root cause" holds anyway. Two shapes only: COMPARE (a table Case | Before it | Deciding value | Result: the same code,
// different results) and PATH (the numbered list, one box per step). Anything else, or a table or list that cannot be
// read safely: no picture, the text as before. A box says OBSERVED only for what the recording holds, and says what was
// recorded (a value read in the debugger, a test result, a code change); the rest is the agent's own words.
var PV_STEP={id:null,n:0};
function pvPlain(x){return String(x||'').replace(/[`*]/g,'').trim();}
function pvCells(l){return l.trim().replace(/^\|/,'').replace(/\|$/,'').split('|').map(function(c){return c.trim();});}
// (REC-270: an argument may itself be a call: tierPercent(customer.tier()); three levels)
var PV_ARGS='(\\((?:[^()]|\\((?:[^()]|\\([^()]*\\))*\\))*\\))?',PV_NAME=new RegExp('^[A-Za-z_$][\\w$]*'+PV_ARGS+'(\\.[A-Za-z_$][\\w$]*'+PV_ARGS+')*$'),
  // REC-258: also "both pass", "all 4 tests pass", "now passes"; never "not all pass", "0 pass" or "2 of 4 pass"
  PV_GOOD=/^(?:(?:both|all|each|every|the|now|still|also|it|they|two|three|four|[1-9]\d*|tests?|cases?)\s+){0,4}(passes|passed|pass|correct|right|ok|works?)\b[\s:,;.\u2013\u2014-]*/i,
  PV_BAD=/^(?:(?:both|all|each|every|the|now|still|also|it|they|two|three|four|[1-9]\d*|tests?|cases?)\s+){0,4}(fails|failed|fail|wrong|incorrect|error|broken)\b[\s:,;.\u2013\u2014-]*/i;
// One cell: `Name` = `value`, and the words around them. A cell without a name is its words alone.
function pvCell(c){var o={ok:null,name:'',value:null,text:''},t=String(c||'').replace(/^\*\*(.*?)\*\*/,'$1').trim();
  if(/^[^\w`*-]+\s*[A-Za-z]/.test(t))t=t.replace(/^[^\w`*-]+\s*/,'');   // a tick or a cross before the word
  t=t.replace(/^((?:\w+\s*:\s*)?)`([^`=]+?)\s*=\s*([^`=]+)`/,'$1`$2` = `$3`').replace(/^((?:\w+\s*:\s*)?`[^`]+`\s*=\s*)([^\s`,;]*[\dA-Z"'\[{][^\s`,;]*|[^\s`,;]+(?=\s*(?:$|[,;.(])))/,'$1`$2`');   // `name = value` in one, or a bare value
  if(!t||/^[-\u2013\u2014]+$/.test(t)){o.none=true;return o;}
  if(PV_GOOD.test(t)){o.ok=true;t=t.replace(PV_GOOD,'');}else if(PV_BAD.test(t)){o.ok=false;t=t.replace(PV_BAD,'');}
  // REC-282: "correct: passes `ShopTest.order`": the verdict said twice
  if(o.ok!==null&&(o.ok?PV_GOOD:PV_BAD).test(t))t=t.replace(o.ok?PV_GOOD:PV_BAD,'');
  var m=t.match(/^`([^`]+)`\s*/);
  if(m&&PV_NAME.test(m[1])&&/[A-Za-z]{2}/.test(m[1])){o.name=m[1];t=t.slice(m[0].length);
    var v=t.match(/^(?:=|is|was|returns?|gives?|got)\s*`([^`]*)`\s*/i);if(v){o.value=v[1];t=t.slice(v[0].length);}}
  // REC-270: any other expression written as `expression` = `value`: (int) tier.charAt(4), a + b
  else if((m=t.match(/^`([^`]*[A-Za-z]{2}[^`]*)`\s*=\s*`([^`]*)`\s*/))&&!/[=;]/.test(m[1])){o.name=m[1].trim();o.value=m[2];o.expr=true;t=t.slice(m[0].length);}
  else if((m=t.match(/^`([^`]+)`\s*(?=$|[,;.])/))&&o.ok!==null){o.value=m[1];t=t.slice(m[0].length);}
  o.word=/^[^\w`]*(?:\w+\s+){0,4}(pass|fail)/i.test(String(c))?(o.ok?'passes':'fails'):o.ok?'correct':'wrong';
  o.text=t.replace(/^[\s,;:.=\u2013\u2014]+/,'').trim();return o;}
// The table, or null when it is not one the picture can show: the four columns (or three without "Before it"), 2 to 4
// rows of that many cells, every result starting with a word that says right or wrong.
function pvCompare(lines){var R=lines.map(pvCells),h=R[0].map(function(c){return pvPlain(c).toLowerCase();}),n=h.length;
  if(n<3||n>4||!/^(case|situation|run|when)\b/.test(h[0])||!/\bvalue\b/.test(h[n-2])||!/^(result|outcome)\b/.test(h[n-1]))return null;
  if(R.length<3||!R[1].every(function(c){return /^:?-+:?$/.test(c);}))return null;
  var B=R.slice(2);if(B.length<2||B.length>4||B.some(function(r){return r.length!==n||!pvPlain(r[0]);}))return null;
  var rows=B.map(function(r){return {name:pvPlain(r[0]).replace(/^\d+[.)]\s*/,'').replace(/^(passes|passed|fails|failed|correct|wrong)\s*[:\u2013\u2014-]\s*(?=\S)/i,'').replace(/(\S)\s*(?:\((?:passes|fails)\)|\b(?:passes|fails))$/i,'$1').trim(),before:n===4?pvCell(r[1]):null,value:pvCell(r[n-2]),result:pvCell(r[n-1])};});
  // REC-298: "wrong: retry during the review" | "returns 1082": the verdict stands with the case, not with the result
  rows.forEach(function(r,i){var m=r.result.ok===null&&!r.result.none&&pvPlain(B[i][0]).match(/^(correct|passes|passed|wrong|incorrect|fails|failed)\s*[:\u2013\u2014-]\s*\S/i);
    if(m){r.result.ok=/^(correct|pass)/i.test(m[1]);r.result.word=/^(pass|fail)/i.test(m[1])?(r.result.ok?'passes':'fails'):r.result.ok?'correct':'wrong';}});
  // REC-243: a case without a value is honest ("Not read"); only a table with no value at all is no picture
  // REC-258: a result that does not say right or wrong costs that case its mark, not the whole picture
  if(rows.every(function(r){return r.result.ok===null;})||rows.every(function(r){return r.value.none;}))return null;
  return {kind:'compare',cols:n,head:R[0].map(pvPlain),rows:rows};}
// The table of steps, or null: Step | Place | What happens, and Value read when there is one; 2 to 6 rows.
function pvSteps(lines){var R=lines.map(pvCells),h=R[0].map(function(c){return pvPlain(c).toLowerCase();}),n=h.length;
  if(n<3||n>4||!/^(step|#|no)\b|^#$/.test(h[0])||!/^(place|where|line)\b/.test(h[1])||!/^what\b/.test(h[2])||(n===4&&!/\bvalue\b/.test(h[3])))return null;
  if(R.length<4||!R[1].every(function(c){return /^:?-+:?$/.test(c);}))return null;
  var B=R.slice(2);if(B.length>6||B.some(function(r){return r.length!==n||!pvPlain(r[2]);}))return null;
  var S=B.map(function(r){var m=new RegExp(FV_REF.source).exec(r[1]),v=n===4?pvCell(r[3]):null;// REC-270: a place of several lines, File.java:40-42
    if(v&&v.name&&v.value==null){v.text='`'+v.name+'` '+v.text;v.name='';}   // a name without a value is part of the words
    var to=m&&(r[1].slice(m.index+m[0].length).match(/^\s*[-\u2013]\s*(\d{1,6})\b/)||[])[1];return {ref:m?[m[2],m[3]]:null,to:to&&+to>+m[3]?+to:null,text:r[2],value:v&&!v.none?v:null};});
  return S.filter(function(s){return s.ref;}).length*2<S.length?null:{kind:'path',steps:S};}
// The numbered list (an answer without a table), or null: 2 to 6 short steps, most of them naming their File.java:line.
function pvPath(items){if(items.length<2||items.length>6)return null;
  var S=items.map(function(t){var m=new RegExp(FV_REF.source).exec(t),s={ref:m?[m[2],m[3]]:null,text:t};
    if(m){var r=(m[2]+':'+m[3]).replace(/[.*+?^${}()|[\]\\\/]/g,'\\$&');
      s.text=t.replace(new RegExp('\\s*\\((?:at |in )?`?'+r+'`?\\)'),'').replace(new RegExp('^(?:At |In )?`?'+r+'`?\\s*[:,\\u2013\\u2014-]*\\s*'),'');}
    return s;});
  if(S.some(function(s){return s.text.length>320||!s.text.trim();})||S.filter(function(s){return s.ref;}).length*2<S.length)return null;
  return {kind:'path',steps:S};}
// The "Root cause" text in three parts: the words before the table or list, the picture, the words after it.
function pvSplit(cause){var L=String(cause||'').split('\n'),i,j,p=null,a=0,b=0,fence=false;
  for(i=0;i<L.length&&!p;i++){if(/^\s*(```|~~~)/.test(L[i])){fence=!fence;continue;}if(fence)continue;
    if(/^\s*\|.*\|\s*$/.test(L[i])){j=i;while(j<L.length&&/^\s*\|.*\|\s*$/.test(L[j]))j++;p=pvCompare(L.slice(i,j))||pvSteps(L.slice(i,j));a=i;b=j;i=j-1;}
    else if(/^\s{0,3}\d+[.)]\s/.test(L[i])){var it=[];j=i;
      while(j<L.length&&(/^\s{0,3}\d+[.)]\s/.test(L[j])||(/^\s{2,}\S/.test(L[j])&&!/^\s*([-*+]\s|```|~~~)/.test(L[j])))){
        if(/^\s{0,3}\d+[.)]\s/.test(L[j]))it.push(L[j].replace(/^\s*\d+[.)]\s+/,'').trim());else it[it.length-1]+=' '+L[j].trim();j++;}
      p=pvPath(it);a=i;b=j;i=j-1;}}
  if(!p)return null;
  var lab=function(t,w){return t.replace(new RegExp('^\\s*(\\*\\*|__)?\\s*('+w+')\\s*:?\\s*(\\*\\*|__)?\\s*:?[ \\t]*$','im'),'').replace(new RegExp('^\\s*(\\*\\*|__)('+w+')\\s*:?\\s*(\\*\\*|__)\\s*:?\\s*','im'),'').trim();};
  // the label may carry a remark ("**What happened** (the debugger run):"): the line only introduced the table or list
  var bl=L.slice(0,a);for(i=bl.length-1;i>=0&&!bl[i].trim();i--);if(i>=0&&/^\s*(\*\*|__|#+\s*)\s*what happened\b/i.test(bl[i]))bl.splice(i,1);
  p.before=lab(lab(bl.join('\n'),'what happened'),'in short');p.after=L.slice(b).join('\n').trim();return p;}

// ---- what the recording holds for a box
function pvNorm(e){return String(e||'').replace(/\s+/g,'').replace(/\.(toString|toPlainString|name)\(\)$/,'').replace(/\(\)/g,'').replace(/^this\./,'');}
// (IntelliJ writes the object after a value it shows as text: "0.20" {BigDecimal@2681})
// (a time without its fraction of a second is the same time: an answer writes 19:02:54Z for 19:02:54.092343Z)
function pvVal(v){return String(v==null?'':v).trim().replace(/(T\d\d:\d\d:\d\d)\.\d+(?=Z|[+-]\d)/g,'$1').replace(/^(\S[\s\S]*?)\s+\{[\w$.\[\]]+@\d+\}$/,'$1').replace(/^"([\s\S]*)"$/,'$1').replace(/\s+/g,'');}
// REC-270: the value in the recording is the one the answer gives; one the answer shortened with three dots: its parts, in order
function pvEq(rec,said){var a=pvVal(rec),b=pvVal(said);if(a===b)return true;if(!/\.\.\.|\u2026/.test(b))return false;
  var P=b.split(/\.\.\.|\u2026/).filter(Boolean),at=0;return P.join('').length>=12&&P.every(function(x){var i=a.indexOf(x,at);at=i+x.length;return i>=0;});}
// two names for the same thing: equal, or one is the other's end (ACTIVE and PromotionRegistry.ACTIVE)
// (this.region is never that.region)
function pvSame(a,b){var own=function(x){return /^\s*this\./.test(String(x||''));},far=function(x){return !own(x)&&pvNorm(x).indexOf('.')>0;};
  if((own(a)&&far(b))||(own(b)&&far(a)))return false;
  // REC-259: tierPercent (or tierPercent()) is the call this.tierPercent(customer.tier()): the answer leaves the arguments out
  // REC-270: `repository.find(...).size()`: the answer writes three dots for the arguments
  var dots=/\((?:\.\.\.|\u2026)\)/;if(dots.test(a)!==dots.test(b)){var d=dots.test(a)?a:b,f=d===a?b:a;
    return new RegExp('(^|\\.)'+pvNorm(d).split(/\((?:\.\.\.|\u2026)\)/).map(function(x){return x.replace(/[.*+?^${}()|[\]\\\/]/g,'\\$&');}).join('\\([\\s\\S]*?\\)')+'$').test(String(f).replace(/\s+/g,'').replace(/\.(toString|toPlainString|name)\(\)$/,'').replace(/\(\)/g,''));}
  var x=pvCall(a),y=pvCall(b);if(x.args&&!y.args)a=x.base;else if(y.args&&!x.args)b=y.base;
  a=pvNorm(a);b=pvNorm(b);return !!a&&!!b&&(a===b||a.slice(-b.length-1)==='.'+b||b.slice(-a.length-1)==='.'+a);}
function pvCall(e){e=String(e||'').trim();var o={base:e,args:''},d=0,i=e.length-1;if(e.charAt(i)!==')')return o;
  for(;i>=0;i--){var c=e.charAt(i);if(c===')')d++;else if(c==='('&&--d===0)break;}
  if(i>0&&/[\w$]/.test(e.charAt(i-1))){o.args=e.slice(i+1,-1).trim();o.base=e.slice(0,i);}return o;}
// REC-245: the values inside one read that joins them with text ("region=" + this.region + "  id=" + id gives
// "region=WEST  id=7"): the texts in the expression are found in the result, what stands between them are the values.
// Null when it is not such a read, or when a value cannot be told from the text beside it.
function pvParts1(e,v){var P=[],cur='',d=0,q=false,i,c;e=String(e);
  for(i=0;i<e.length;i++){c=e.charAt(i);if(q){cur+=c;if(c==='\\')cur+=e.charAt(++i)||'';else if(c==='"')q=false;continue;}
    if(c==='"')q=true;else if(/[(\[{]/.test(c))d++;else if(/[)\]}]/.test(c))d--;
    if(c==='+'&&!d&&e.charAt(i+1)!=='+'&&e.charAt(i-1)!=='+'){P.push(cur.trim());cur='';}else cur+=c;}
  P.push(cur.trim());var isText=function(x){return /^"([^"\\]|\\.)*"$/.test(x);};
  if(P.length<2||!P.some(isText)||P.some(function(x){return !x;}))return null;
  for(i=1;i<P.length;i++)if(!isText(P[i])&&!isText(P[i-1]))return null;
  var names=[],re=P.map(function(x){if(isText(x)){try{return JSON.parse(x).replace(/[.*+?^${}()|[\]\\\/]/g,'\\$&');}catch(z){return '(?!)';}}names.push(x);return '([\\s\\S]*?)';}).join('');
  var m=new RegExp('^'+re+'$').exec(String(v).trim().replace(/\s*\{[\w$.\[\]]+@\d+\}$/,'').replace(/^"([\s\S]*)"$/,'$1'));
  return m?names.map(function(n,x){return {e:n,v:m[x+1]};}):null;}
// The read gives this value of this name: the expression is the name, or one of the parts it joins
function pvGives(r,name,value){if(pvSame(r.e,name))return pvEq(r.v,value);if(pvVal(value)==='')return false;
  if(r.parts===undefined)r.parts=pvParts1(r.e,r.v);
  // two parts the name could mean, with different values: not told apart, so not found
  var L=(r.parts||[]).filter(function(p){return pvSame(p.e,name);});return L.length>0&&L.every(function(p){return pvEq(p.v,value);});}
function pvFrames(s){var l=(s.reader||[]).filter(function(x){return /^Frames: /.test(x);})[0];
  return l?l.slice(8).split(' < ').map(function(f){var m=f.trim().match(/([\w$]+)\.([\w$<>]+):(\d+)$/);return m?{c:m[1],m:m[2],line:+m[3]}:null;}).filter(Boolean):s.cls?[{c:String(s.cls).split('.').pop(),m:s.method,line:s.line}]:[];}
function pvBare(n,by){n=String(n||'');for(var p=null;p!==n;){p=n;n=n.replace(/\([^()]*\)/g,by||'');}return n;}   // without the arguments, also nested ones
function pvOwner(n){var m=pvBare(n).split('.');return m.length>1?{c:m[m.length-2],m:m[m.length-1]}:{c:m[0],m:''};}
// before the change to the code, or after it: the same first and last change as the Changes & Validation tab
var PV_FIXED=/\b(after|with)\b.*\b(fix|change)/i;
// ("PriceTest after SaleTest (before the fix)" is a case before it)
var PV_UNFIXED=/\b(before|without)\b[^,;]{0,12}\b(fix|change)/i;
function pvAfterFix(row){return PV_FIXED.test(row.name)&&!PV_UNFIXED.test(row.name);}
function pvPhase(row,st){var fixed=pvAfterFix(row),v=cvState(st),any=!!v&&v.CE.length>0;
  return function(n){return fixed?any&&n>v.last:!any||n<v.first;};}
// REC-244: an evaluate call that changes the program (an assignment, or a call whose name says so) makes every later read
// of that run the agent's experiment, not the program's own behaviour. add() is left out: BigDecimal.add changes nothing.
var PV_CHANGES=/(^|[^=!<>])=(?![=])|\.(start|stop|end|put\w*|remove\w*|clear\w*|set[A-Z]\w*|set|delete\w*|save\w*|update\w*|insert\w*|register\w*|activate\w*|deactivate\w*|enable\w*|disable\w*|reset\w*|addAll)\(/;
function pvChanges(e){return PV_CHANGES.test(String(e).replace(/"([^"\\]|\\.)*"/g,'""'));}
// REC-259: also the variables a pause shows, and those of a frame the agent read (shown: not asked for by name)
function pvShown(s){var L=(s.reader||[]).join('\n').split('\n'),h=-1,ti=0,vi=0,out=[];
  if(s.kind==='STOP'){L.forEach(function(l,i){if(h<0){if(/^Variable\s+Type\s+Value\s*$/.test(l)){h=i;ti=l.indexOf('Type');vi=l.indexOf('Value');}return;}
      var n=l.slice(0,ti).trim(),v=l.slice(vi).trim();if(/^[A-Za-z_$][\w$]*$/.test(n)&&n!=='this'&&v&&!/\u2026$/.test(v)&&l.charAt(vi-1)===' ')out.push([n,v]);});}
  else L.forEach(function(l){var m=l.replace(/^Result: /,'').match(/^[\s\u2500-\u257f]*\+?\s*([A-Za-z_$][\w$]*(?:\[\d+\])?) = (.+)$/);if(m&&m[1]!=='this')out.push([m[1],m[2]]);});
  return out;}
function pvReads(st){var P=null,R=[],by=0;st.seen.forEach(function(s){if(!st.done(s))return;if(s.kind==='STOP'&&s.cls)P=s;
    // REC-270: what the answer to a resume or a step shows is of the pause it ended at, recorded just after it
    // REC-289: only when that is the same line; "already paused" shows the pause it was at before
    if(s.tool==='xdebug_control_session'&&s.status==='OK'){var at=(String(edArg(s,'newPosition')||'').match(/"line":\s*(\d+)/)||[])[1];var q=st.seen.filter(function(x){return x.n>s.n&&x.n<=s.n+3&&x.kind==='STOP'&&x.cls&&st.done(x);})[0];
      if(q&&(!at||+at===+q.line))pvShown(s).forEach(function(x){R.push({n:q.n,e:x[0],v:x[1],p:q,by:by,shown:true});});}
    if(P&&(s===P||s.tool==='xdebug_get_frame_values'&&s.status==='OK'))pvShown(s).forEach(function(x){R.push({n:s.n,e:x[0],v:x[1],p:P,by:by,shown:true,deep:+(edArg(s,'frameIndex')||0)>0});});
    if(/^(Program ended|Debug session started)/.test(s.title||''))by=0;
    if(s.tool==='xdebug_evaluate_expression'&&!by&&pvChanges(edArg(s,'expression')||''))by=s.n;
    if(s.tool!=='xdebug_evaluate_expression'||s.status!=='OK'||!P)return;
    var e=edArg(s,'expression'),l=(s.reader||[]).filter(function(x){return /^Result:/.test(x);})[0];if(!e||!l)return;
    var v=l.replace(/^Result:\s*/,''),k=v.indexOf(' = ');k=v.indexOf(e+' = ')===0?e.length:k;if(k<0)return;
    R.push({n:s.n,e:e,v:v.slice(k+3),p:P,by:by});});return R;}
function pvTag(kind,what){return '<span class="tag '+(kind==='o'?'obs':'agent')+'">'+(kind==='o'?'OBSERVED':'AGENT')+'</span>'+(what?' <span class="pvsrc">'+what+'</span>':'');}
// REC-240: did this test run list the test, and how did it end? true, false, or null when it is not listed. A run of one
// class or method lists its tests without the class, which is then in the run's own name.
function pvEnded(k,c,m){var is=function(n){var a=n.replace(/\(.*$/,'').split('.');
    return a[a.length-1]===m&&(a.length>1?a[a.length-2]===c:String(k.name).split('.').indexOf(c)>=0);};
  return (k.fn||[]).some(is)?false:(k.pn||[]).some(is)?true:null;}
// The test a pause was in and how it ended, in the run of that pause: the last one before it that lists the test (IntelliJ's
// run is recorded where it starts), else the next. null: no test the recording knows.
// REC-260: a web request is served by a thread of its own, so its stack does not name the test; the debug session does.
function pvTestAt(p,st){var v=cvState(st),r=null;if(!v)return null;var se=(p.reader||[]).map(function(l){return (String(l).match(/^Session: ([A-Z][\w$]*)\.([a-z_$][\w$]*)$/)||[]);}).filter(function(m){return m[0];})[0],T=v.checks.filter(function(k){return k.k==='test'&&!k.ctrl;});
  pvFrames(p).some(function(f){var L=T.map(function(k){return {n:k.s.n,ok:pvEnded(k,f.c,f.m)};}).filter(function(x){return x.ok!==null;});
    if(!L.length)return false;var b=L.filter(function(x){return x.n<p.n;});r={c:f.c,m:f.m,ok:(b.length?b[b.length-1]:L[0]).ok};return true;});
  if(!r&&se&&D.steps.some(function(s){var m=(s.title||'').match(CV_TEST_RUN);return m&&m[1]===se[1]+'.'+se[2];})){var k=T.filter(function(k){return k.s.n<p.n;}).map(function(k){return pvEnded(k,se[1],se[2]);}).filter(function(x){return x!==null;});
    r={c:se[1],m:se[2],ok:k.length?k[k.length-1]:null};}
  return r;}
// A value: read at a pause in the same phase (before the change, or after it). Read inside the result's own method: its
// steps. Read only elsewhere: says where. Not in the recording: the agent's words. Read only in a test that ended the other
// way than this case (it passed, the case is the failing one): the value was seen, but not in this case, so it stays the
// agent's conclusion, and the box says where it was seen.
// at: only what was read at the pause of this step (REC-290)
function pvValueTag(c,row,st,at){if(c.value==null||!c.name)return null;var ph=pvPhase(row,st),o=pvRowTest(row,st),
    H=pvReads(st).filter(function(r){return ph(r.n)&&(at==null||r.p.n===at)&&pvGives(r,c.name,c.value);});if(!H.length)return null;
  if(H.some(function(r){return !r.shown;}))H=H.filter(function(r){return !r.shown;});   // a value the agent asked for by name says more
  var own=H.filter(function(r){return r.by;});H=H.filter(function(r){return !r.by;});
  if(!H.length)return {not:pvTag('a','read after the agent itself changed the program '+fvSteps([own[0].by]))};
  // REC-242: the agent itself says that it did not read this value in this case (put in by hand, or concluded)
  if(/\b(not (been )?(read|observed|seen)|recreated|re-created|replayed|simulated|by hand|inferred|assumed|concluded|follows from)\b/i.test(c.text))
    return {not:pvTag('a','its own words say it was not read in this case')};
  if(row.result.ok!=null){var no=[],yes=H.filter(function(r){var t=pvTestAt(r.p,st);if(!t||t.ok===row.result.ok||(t.ok===null&&(!o.m||t.c===o.c&&t.m===o.m)))return true;no.push([r,t]);return false;});
    if(!yes.length)return {not:pvTag('a','read in '+esc(no[0][1].c+'.'+no[0][1].m+'()')+(no[0][1].ok===null?', not in this case':', which '+(no[0][1].ok?'passed':'failed'))+' '
      +fvSteps(no.filter(function(x){return x[1].c===no[0][1].c&&x[1].m===no[0][1].m;}).map(function(x){return x[0].n;})))};
    H=yes;}
  var I=o.m?H.filter(function(r){return pvFrames(r.p).some(function(f){return f.c===o.c&&f.m===o.m;});}):[],
    out=I.length?I:H;
  // REC-247: where it was read, and the name as it was read (bestRate() was PromotionRegistry.bestRate(); this.region is the
  // region of the class the program was in)
  var top=pvFrames(out[0].p)[0]||null,full=pvSame(out[0].e,c.name)?out[0].e:((out[0].parts||[]).filter(function(q){return pvSame(q.e,c.name);})[0]||{e:c.name}).e;
  full=full.trim().replace(/\.(toString|toPlainString|name)\(\)$/,'');   // how it was printed is not part of the name
  if(pvCall(full).args&&!pvCall(c.name).args)full=pvCall(full).base+'()';   // the answer left the arguments out
  c.at=out[0].deep?null:top;if(/^\s*this\./.test(full)&&top)c.name=top.c+'.'+full.trim().slice(5);
  else if(PV_NAME.test(full)&&pvOwner(full).m&&!pvOwner(c.name).m)c.name=full;
  // the tag is about the value shown large; other values named beside it are looked up too, else they are the agent's
  var rest=[];String(c.text||'').replace(/`([^`=]+?)\s*=\s*([^`=]+)`|`([^`=]+)`\s*=\s*`([^`]+)`/g,function(_,a,b,x,y){rest.push([(a||x).trim(),(b||y).trim()]);return _;});
  // (beside it, a variable shown at the same pause counts too)
  var same=pvReads(st).filter(function(r){return ph(r.n)&&!r.by&&out.some(function(q){return q.p===r.p;});}),open=rest.some(function(p){return !same.some(function(r){return pvGives(r,p[0],p[1]);});});
  // REC-251: the case names one test, the value was read while another one ran (both in the failing run): say which
  var w=o.m&&!I.length?pvTestAt(out[0].p,st):null,dur=w&&(w.c!==o.c||w.m!==o.m)?', during '+esc(w.c+'.'+w.m+'()'):'';
  return pvTag('o',(out[0].shown?'shown at the pause':'read in the debugger')+dur+' '+fvSteps(out.map(function(r){return r.n;})))+(open?' '+pvTag('a','the other values'):'');}
// The test a result names. A method alone counts when the recorded test runs know it in one class only.
function pvTestOf(name,st){var o=pvOwner(name),v,C={};if(o.m||!o.c||!(v=cvState(st)))return o;
  v.checks.forEach(function(k){if(k.k==='test')(k.fn||[]).concat(k.pn||[]).forEach(function(n){var a=n.replace(/\(.*$/,'').split('.');if(a.length>1&&a[a.length-1]===o.c)C[a[a.length-2]]=1;});});
  var L=Object.keys(C);return L.length===1?{c:L[0],m:o.c}:o;}
// The test a case is about: the one its result names, else the first one its own name holds that a recorded run lists
function pvRowTest(row,st){if(row.result.name)return pvTestOf(row.result.name,st);var v=cvState(st),r=null;
  if(v)(String(row.name||'').match(/[A-Za-z_$][\w$]*\.[a-z_$][\w$]*/g)||[]).some(function(n){var o=pvOwner(n);
    if(!v.checks.some(function(k){return k.k==='test'&&pvEnded(k,o.c,o.m)!==null;}))return false;r=o;return true;});
  // REC-250: "Full run, before fix: customersPayTheListPrice": the method alone, when the recorded runs know it in one class only
  if(!r)(String(row.name||'').match(/(^|[^.\w$])[a-z_$][\w$]*(?![\w$.])/g)||[]).some(function(n){var o=pvTestOf(n.replace(/^[^\w$]/,''),st);if(!o.m)return false;r=o;return true;});
  return r||{c:'',m:''};}
// REC-261: "After the fix: both pass" names no test of its own: the tests of the other cases, all of them passed after it
function pvPeersTag(row,rows,st){var v=cvState(st);if(!v||!pvAfterFix(row)||row.result.ok!==true)return null;
  var N={},hit=[];rows.forEach(function(r){if(r===row)return;var o=pvRowTest(r,st);if(o.m)N[o.c+'.'+o.m]=1;});N=Object.keys(N);
  if(!N.length||!N.every(function(n){var c=v.cases.filter(function(x){return x.name===n;})[0];if(c&&c.ok)hit.push(cvStepOf(v,c));return c&&c.ok;}))return null;
  return pvTag('o',(N.length>1?'tests':'test')+' passed '+fvSteps(hit));}
// REC-259: the numbers of a result as the program printed them ("imported 199, rejected 0"): each with the word before it,
// a number long enough to be unmistakable alone
function pvOutTag(c,row,st,named){var v=cvState(st),O=v&&(pvAfterFix(row)?v.outA:v.outB),t=(c.was!=null?c.was:[named&&/^[A-Za-z]+$/.test(c.name||'')?c.name:'',c.value||'',c.text||''].join(' ')).replace(/[`*]/g,''),N=[],r=null;if(!O||!O.length)return null;
  // REC-271: or all of them in one printed line that also has the id the case names ("CUST-0427 ... 2% INR 249.60")
  var ids=String(row.name||'').match(/\b[A-Za-z]+[-_#]?\d[\w-]*/g)||[];
  t.replace(/([A-Za-z]+)?([\s:=]*)(-?\d[\d.,]*%?)/g,function(_,w,g,n){n=n.replace(/[.,]$/,'');N.push([w||'',n]);return _;});if(!N.length)return null;
  O.some(function(o){var L=o.lines.join('\n'),q=function(x){return x.replace(/[.*+?^${}()|[\]\\\/]/g,'\\$&');};
    var tok=function(l,n){return new RegExp('(^|[^\\d.,])'+q(n)+'(?![\\d%]|[.,]\\d)').test(l);};
    if(ids.length&&o.lines.some(function(l){return ids.some(function(i){return l.indexOf(i)>=0;})&&N.every(function(x){return tok(l,x[1]);});})){r=o;return true;}
    if(N.every(function(x){return x[1].length>=6?L.indexOf(x[1])>=0:!!x[0]&&new RegExp('\\b'+q(x[0])+'\\b\\W+'+q(x[1])+'(?![\\d.,]*\\d)','i').test(L);}))r=o;return !!r;});
  return r?pvTag('o','printed by the program '+fvStepLink(r.n)):null;}
// REC-259: "throws DateTimeException": the debugger paused on it, or showed it at a pause
function pvThrownTag(c,row,st){var m=((c.name||'')+' '+(c.value||'')+' '+(c.text||'')).match(/\b([A-Z][\w$]*(?:Exception|Error))\b/),ph=pvPhase(row,st),P=null,hit=null;if(!m)return null;
  st.seen.forEach(function(s){if(hit||!st.done(s))return;if(s.kind==='STOP'&&s.cls)P=s;if(P&&ph(P.n)&&(s===P||s.tool==='xdebug_get_frame_values')&&new RegExp('(^|[^\\w$])'+m[1]+'(?![\\w$])').test((s.reader||[]).join(' ')))hit=P;});
  return hit?pvTag('o','the program was paused on it '+fvStepLink(hit.n)):null;}
// REC-291: the case names a test, and every recorded run of it in this phase ended the other way: what the program printed
// there is of another case
function pvOtherEnd(row,o,st){var v=cvState(st),ph=pvPhase(row,st);if(!v||!o.m||row.result.ok==null)return false;
  var E=v.checks.filter(function(k){return k.k==='test'&&!k.ctrl&&ph(k.s.n);}).map(function(k){return pvEnded(k,o.c,o.m);}).filter(function(x){return x!==null;});
  return E.length>0&&E.indexOf(row.result.ok)<0;}
// REC-290: several boxes with the same place and the same value, read at fewer pauses than there are boxes. As many pauses
// at that place as boxes: each box is its own pause, in order. Else it is not known which box the value was read for.
function pvVisits(S,st,E){var out={},g={};
  S.forEach(function(s,i){if(!s.ref||!s.value||s.value.value==null||!s.value.name)return;var k=[s.ref[0].split('/').pop(),s.ref[1],s.to||'',s.value.name,s.value.value].join('|');(g[k]=g[k]||[]).push(i);});
  Object.keys(g).forEach(function(k){var I=g[k],s=S[I[0]],c=k.split('|')[0].replace(/\.(java|kt)$/,''),to=s.to||+s.ref[1],read={};if(I.length<2)return;
    pvReads(st).forEach(function(r){if((!E.length||r.n<E[0].n)&&pvGives(r,s.value.name,s.value.value))read[r.p.n]=r.n;});var n=Object.keys(read).length;if(!n||n>I.length)return;
    var P=st.seen.filter(function(x){return x.kind==='STOP'&&x.cls&&st.done(x)&&(!E.length||x.n<E[0].n)&&pvFrames(x).some(function(q){return q.c===c&&q.line>=+s.ref[1]&&q.line<=to;});}).map(function(x){return x.n;});
    if(n===I.length&&(P.length!==n||P.some(function(x){return read[x]==null;})))return;   // REC-302: read at each of them: each box its own pause
    I.forEach(function(i,j){out[i]={at:P.length===I.length?P[j]:-1,read:Object.keys(read).map(function(x){return read[x];})};});});
  return out;}
function pvTestTag(c,row,st){var o=pvRowTest(row,st);if(!o.m||c.ok===null)return null;var ph=pvPhase(row,st),v=cvState(st);if(!v)return null;
  var hit=v.checks.filter(function(k){return k.k==='test'&&!k.ctrl&&ph(k.s.n)&&pvEnded(k,o.c,o.m)===c.ok;});
  return hit.length?pvTag('o','test '+(c.ok?'passed':'failed')+' '+fvSteps(hit.map(function(k){return k.s.n;}))):null;}
function pvChangeTag(c,row,E){if(!pvAfterFix(row))return null;
  var o=pvOwner(c.name),h=E.filter(function(e){var f=String(e.file).replace(/\.(java|kt)$/,'');return f===o.c||f===o.m;});
  return h.length?pvTag('o','code change recorded '+fvSteps(h.map(function(e){return e.n;}))):null;}

// ---- names that open the code: only classes the recording knows (a pause, a file the agent read, changed or named)
function pvKnown(st){var K={},add=function(c){return K[c]||(K[c]={n:0,m:{}});};
  st.seen.forEach(function(s){if(!st.done(s))return;
    if(s.kind==='STOP'&&s.cls)pvFrames(s).forEach(function(f){if(/^(JUnit|Idea|Repeater|TestsRepeater)/.test(f.c))return;var k=add(f.c);if(!k.n)k.n=s.n;if(!k.m[f.m])k.m[f.m]=s.n;});
    var p=/^(Read|Edit|MultiEdit|Write)$/.test(s.tool||'')&&edArg(s,'file_path'),m=p&&String(p).match(/([\w$]+)\.(java|kt)$/);if(m)add(m[1]).f=m[1]+'.'+m[2];});
  Object.keys(an().refs||{}).forEach(function(r){var m=r.match(/^([\w$]+)\.(java|kt):/);if(m)add(m[1]).f=m[1]+'.'+m[2];});
  Object.keys(K).forEach(function(c){Object.keys(K[c].m).forEach(function(m){(K['.'+m]=K['.'+m]||{one:{}}).one[c]=1;});});return K;}
function pvLink(label,name,K){var o=pvOwner(name),k=K[o.c],m=o.m;
  if(!k||o.c.charAt(0)==='.'){k=null;var one=!o.m&&K['.'+o.c]?Object.keys(K['.'+o.c].one):[];if(one.length===1){m=o.c;o={c:one[0],m:m};k=K[o.c];}}   // a method alone: only when one class has it
  if(!k)return label;
  if(M&&M.live)return '<a href="#" class="pvl" title="Open '+esc(o.c+(m?'.'+m:''))+' in IntelliJ IDEA" onclick="return adCall(\'openSource\',\''+esc(k.f||o.c+'.java')+'\',\''+'member:'+esc(m||o.c)+'\')">'+label+'</a>';
  var n=(m&&k.m[m])||k.n;return n?'<a href="#" class="pvl" title="Go to step '+n+' in the Timeline: the program paused in '+esc(o.c+(m&&k.m[m]?'.'+m:''))+'" onclick="return fvGo('+n+')">'+label+'</a>':label;}
function fvNames(html,K){for(var k in K)return html.replace(/<code>([^<]*)<\/code>/g,function(all,t){return PV_NAME.test(t)?pvLink(all,t,K):all;});return html;}

// ---- the picture
// REC-249 (Ayan, 26 Dec 12:45): a wrong result shows the actual and the expected value side by side. Read from the ways an
// answer says it: `960.00`, expected `1200.00` / 960.00, expected 1200.00 / expected 1200.00 but was 960.00. No expected
// value that can be read: the cell as it is.
function pvExpect(c){if(c.ok!==false||c.exp!=null)return;var V='(?:`([^`]+)`|"([^"]+)"|(-?\\d+(?:[.,]\\d+)*))',t=String(c.text||''),
    m=new RegExp('\\b(?:instead of|(?:but )?expected(?: value)?(?: is| was|:| =)?)\\s*'+V,'i').exec(t);if(!m)return;
  // "discount 2%, INR 249.60, expected 17%": the value of the same unit is the actual one
  if(m[3]&&t.charAt(m.index+m[0].length)==='%'){var u=t.slice(0,m.index).match(/(-?\d+(?:[.,]\d+)*)%/);if(c.value!=null&&!/%$/.test(c.value)||!u&&c.value==null)return;
    c.value=c.value||u[1]+'%';c.exp=m[3]+'%';
    // REC-271: "2%, INR 249.60, expected 17%, INR 2,121.60": what follows the expected value is expected too
    var bf=t.slice(0,m.index).replace(/[\s,;:]+$/,''),af=t.slice(m.index+m[0].length+1),fo=(af.match(/^(?:\s*,\s*(?:[A-Z]{3}|[$\u20ac\u00a3\u20b9])?\s?-?\d[\d.,]*%?)+/)||[''])[0].replace(/[.,]$/,'');
    c.was=[c.value,bf].join(' ');if(u&&bf.indexOf(u[1]+'%')===0)bf=bf.slice(u[1].length+1).replace(/^[\s,;:]+/,'');
    c.text=(bf+(fo?(bf?', ':'')+'expected '+fo.replace(/^[\s,]+/,''):'')+af.slice(fo.length)).replace(/[\s,;:]+$/,'').trim();return;}
  var val=function(x){return x[1]||x[2]||x[3];},rest=t.slice(0,m.index)+' '+t.slice(m.index+m[0].length),act=c.value,a;
  if(act==null){a=new RegExp('\\b(?:but )?(?:was|got|actual(?:ly)?(?: value)?|gives|returns)\\b[: =]*'+V,'i').exec(rest)||new RegExp('^\\s*'+V).exec(rest);
    if(!a)return;act=val(a);rest=rest.slice(0,a.index)+' '+rest.slice(a.index+a[0].length);}
  c.value=act;c.exp=val(m);c.text=rest.replace(/^(\s|[,;:.\u2013\u2014-]|\b(?:fails?|failed|but|and|with)\b)+/i,'').replace(/[\s,;:\u2013\u2014-]+$/,'').replace(/\s+([,;.])/g,'$1').trim();if(/^[.()\s]*$/.test(c.text))c.text='';}
// (tier.replace('x', ' ').trim() is one expression, not the class "replace" with a method "trim")
function pvBox(c,o){var chain=!!c.expr||/\u0001\s*\.\s*[\w$]/.test(pvBare(c.name,'\u0001')),w=chain?{c:'',m:''}:pvOwner(c.name),call=!chain&&!w.m&&/\)$/.test(c.name||''),cls=chain||call?'':c.name?(w.m?w.c:w.c):'',arg=pvCall(c.name).args,me=chain||call?c.name:c.name&&w.m?w.m+(arg?'('+arg+')':(/\)$/.test(c.name)||o.method?'()':'')):'';
  return '<div class="pvb'+(o.k?' '+o.k:'')+(o.dash?' dash':'')+(o.off?' pvoff':'')+'"'+(o.at||'')+'>'+(o.here?'<span class="pvhere">Starts here</span>':'')
    +(cls?'<span class="pvc">'+pvLink(esc(cls),c.name.indexOf('.')<0?cls:w.c+(o.member===false?'':'.'+w.m),o.K)+'</span>':'')+(me?'<span class="pvm">'+esc(me)+'</span>':'')
    +(c.exp!=null?'<span class="pvx"><span><small>actual</small><b class="pvv">'+esc(c.value)+'</b></span><span><small>expected</small><b class="pvv want">'+esc(c.exp)+'</b></span></span>'
      :c.value!=null?'<span class="pvv'+(String(c.value).length>18?' long':'')+'">'+(esc(c.value)||'&#8220;&#8221;')+'</span>':'')
    +(c.none?'<span class="pvt">'+(o.none||'Nothing')+'</span>':c.text?'<span class="pvt">'+fvLinks(fvNames(mdInline(c.text),o.K))+'</span>':'')
    +(o.code||'')+(o.tag?'<span class="pvf">'+o.tag+'</span>':'')+'</div>';}
// REC-247 (Ayan, 26 Dec 12:00: which class, which method, which variable): the line of code behind a box, with its class,
// method and line. Taken from the recording and the code read with the answer, never asked of the agent, so it costs no
// tokens; no line at hand: the place alone.
function pvInk(l){return esc(l).replace(/(&quot;|&#34;|")((?:(?!\1).)*)\1/g,'<i>$&</i>');}
function pvCode(f,K,refs,line,name){if(!f)return '';var file=(K[f.c]&&K[f.c].f)||f.c+'.java',l=line!=null?line:refs&&refs[file+':'+f.line];
  return '<span class="pvw">'+(l&&l.trim()?'<code>'+pvInk(l.trim())+'</code>':'')+'<span>'+(f.m&&name!==f.c+'.'+f.m?pvLink(esc(f.c+'.'+f.m+'()'),f.c+'.'+f.m,K)+' &#183; ':'')+fvLinks('<code>'+esc(file+':'+f.line)+'</code>','short')+'</span></span>';}
// The place where it starts, for the box of what ran before: only when that box speaks of something in that line (its class,
// its method or a name in the line), so a place that belongs elsewhere is not put there.
function pvStart(c,src,st){if(!src||!src.lines||!src.lines.length||c.none)return null;var file=String(src.path||'').split('/').pop(),cl=file.replace(/\.(java|kt)$/,''),
    n=+src.highlightFrom,i=n-(src.from||1),l=src.lines[i],m='',x;if(!l||!l.trim())return null;
  for(;i>=0&&!m;i--){x=/^\s*(?:(?:public|protected|private|static|final|synchronized|abstract|fun|override|<[^>]+>)\s+)*[\w$<>\[\], .?]*?([a-zA-Z_$][\w$]*)\s*\([^;]*\)\s*(?:throws [\w$., ]+)?(?::\s*[\w$<>?]+\s*)?\{\s*$/.exec(src.lines[i]);
    if(x&&!/^(if|for|while|switch|catch|synchronized|try|return|new|do|else)$/.test(x[1]))m=x[1];}
  var words=((c.name+' '+(c.text.match(/`[^`]+`/g)||[]).join(' ')).match(/[A-Za-z_$][\w$]{2,}/g)||[]).filter(function(w){return !/^(get|set|size|add|put|remove|value|toString|equals|trim|new|return|this|String|true|false|null)$/.test(w);});
  return words.some(function(w){return w===cl||w===m||new RegExp('\\b'+w.replace(/\$/g,'\\$')+'\\b').test(l);})?{c:cl,m:m,line:n,code:l}:null;}
// The failing line of the case's test: where the test stood when it called the code the program paused in
function pvCheckAt(row,st){var o=pvRowTest(row,st),r=null;if(!o.m||row.result.ok!==false)return null;
  st.seen.some(function(s){if(!st.done(s)||s.kind!=='STOP'||!s.cls)return false;r=pvFrames(s).filter(function(f){return f.c===o.c&&f.m===o.m;})[0]||null;return !!r;});return r;}
// "ends NEWYEAR20 in @AfterEach": the change that holds the code the box names
function pvAdded(c,row,E){if(!pvAfterFix(row)||c.none)return [];var w=(c.text.match(/`[^`]+`|\b[A-Z][A-Z0-9_]*[0-9_][A-Z0-9_]*\b/g)||[]).concat(c.name?['`'+c.name+'`']:[]).map(function(x){return x.replace(/[`@()"]/g,'').trim();}).concat(c.name?[c.name]:[]).filter(function(x){return x.length>2;});
  var out=[];E.forEach(function(e){var b=(e.before||[]).slice(),L=(e.after||[]).filter(function(l){var i=b.indexOf(l);if(i>=0){b.splice(i,1);return false;}return !/^\s*import /.test(l)&&w.some(function(x){return l.indexOf(x)>=0;});});
    if(L.length)out.push({n:e.n,file:e.file,lines:L});});return out;}
function pvArrow(k,at,off){return '<div class="pva '+k+(off?' pvoff':'')+'"'+at+' aria-hidden="true"><svg viewBox="0 0 46 20"><path d="M4 10H35" stroke="currentColor" stroke-width="2.5" fill="none"/><path d="M33 4l9 6-9 6z" fill="currentColor"/></svg></div>';}
// REC-302 (run of 29 Dec 2026 16:14): the line where it starts stands in two boxes, the first request (as it should be) and
// the retry. The one meant is told by the agent's own sentences that name the line ("While the retry was paused at line
// 59"): the words that only one of the boxes has. Not told apart: on no box (-1).
// REC-301 (Ayan, 29 Dec 2026 16:24: a click on "OrderService :59" opened the first line of the file): class and line are one
// link, to that line; in the saved report to this box's own pause.
function pvPlace(f,c,s,seen,K,ln){var F=lnFile(f),n=+s.ref[1],t=function(L){return L&&L[n-1]!=null?L[n-1].trim():null;},old=!!F&&(lnMeans(f,n)||!!ln&&!!ln.trim()&&t(F.before)===ln.trim()&&t(F.after)!==ln.trim()),
    lab=esc(c)+'<span class="pvm"> :'+n+(s.to?'\u2013'+s.to:'')+'</span>';
  return (M&&M.live?'<a href="#" class="pvl" title="'+(old?esc(lnTip(f,n,0,'Open in IntelliJ IDEA')):'Open in IntelliJ IDEA (the file as it is now)')+'" onclick="return '+(old?'lnOpen(event,\'openSource\',\''+esc(s.ref[0])+'\','+n+',0)':'adCall(\'openSource\',\''+esc(s.ref[0])+'\',\''+n+'\')')+'">'+lab+'</a>'
    :seen.length?'<a href="#" class="pvl" title="Go to step '+seen[0]+' in the Timeline" onclick="return fvGo('+seen[0]+')">'+lab+'</a>':pvLink(lab,c,K))+(s.to?'':lnMark(f,n,false,old));}
function pvStartBox(steps,where,cause){var W=String(where||'').split(':'),I=[];steps.forEach(function(s,i){if(s.ref&&s.ref[0].split('/').pop()===W[0]&&+W[1]>=+s.ref[1]&&+W[1]<=(s.to||+s.ref[1]))I.push(i);});
  if(I.length<2)return I.length?I[0]:-1;
  var T=function(t){var w={};(String(t).replace(/`[^`]*`/g,' ').toLowerCase().match(/[a-z]{4,}/g)||[]).forEach(function(x){w[x]=1;});return w;},own=I.map(function(i){return T(steps[i].text);}),
    at=new RegExp('(?:line |:)'+W[1]+'(?!\\d)'),L=String(cause||'').split(/\n+|[.!?]\s+/).filter(function(l){return at.test(l);}),
    pick=function(l){var said=T(l.join(' ')),n=own.map(function(w,j){return Object.keys(w).filter(function(x){return said[x]&&own.every(function(o,k){return k===j||!o[x];});}).length;}),m=Math.max.apply(null,n);
      return m&&n.filter(function(x){return x===m;}).length===1?I[n.indexOf(m)]:-1;},b=pick(L.filter(function(l){return /deciding value/i.test(l);}));
  return b>=0?b:pick(L);}
function pvDraw(p,st,where,K,src,refs){var id=(M&&M.id)||'',mx=p.kind==='compare'?p.rows.length:p.steps.length;
  if(PV_STEP.id!==id)PV_STEP={id:id,n:0};var cur=PV_STEP.n>=mx?0:PV_STEP.n,off=function(i){return cur>0&&i+1>cur;},E=edEntries(st.seen),AG=pvTag('a'),h='';
  if(p.kind==='compare'){var c4=p.cols===4,firstBad=p.rows.findIndex(function(r){return r.result.ok===false;});
    h='<div class="pvg'+(c4?'':' c3')+'">'
      +(c4?'<div class="pvh" style="grid-row:1;grid-column:2">'+esc(p.head[1])+'</div>':'')
      +'<div class="pvh key" style="grid-row:1;grid-column:'+(c4?4:2)+'"><span>'+esc(p.head[p.cols-2])+'</span></div><div class="pvh" style="grid-row:1;grid-column:'+(c4?6:4)+'">'+esc(p.head[p.cols-1])+'</div>';
    p.rows.forEach(function(r,i){var bad=r.result.ok===false,k=bad?'bad':r.result.ok?'good':'info',at=function(col){return ' style="grid-row:'+(i+2)+';grid-column:'+col+'"';},x=off(i),
        vt=pvValueTag(r.value,r,st),rv=pvValueTag(r.result,r,st),rt=(rv&&!rv.not?rv:null)||pvTestTag(r.result,r,st)||pvPeersTag(r,p.rows,st),bt=r.before&&r.before.name?pvChangeTag(r.before,r,E):null,ad=r.before?pvAdded(r.before,r,E):[],
        // REC-262: "Starts here" only on the box that speaks of the very place under "Where it starts", else on none
        sa=r.before&&bad&&i===firstBad?pvStart(r.before,src,st):null,sv=!sa&&bad&&i===firstBad?pvStart(r.value,src,st):null,ck=pvCheckAt(r,st),rn=pvRowTest(r,st);
      if(ad.length&&!bt)bt=pvTag('o','code change recorded '+fvSteps(ad.map(function(e){return e.n;})));
      if(r.before&&!bt)bt=pvThrownTag(r.before,r,st);if(!vt&&r.value.value==null&&!r.value.none)vt=pvChangeTag(r.value,r,E)||pvThrownTag(r.value,r,st);
      if(rn.m&&!pvOwner(r.result.name).m)r.result.name=rn.c+'.'+rn.m;pvExpect(r.result);if(!rt&&!pvOtherEnd(r,rn,st))rt=pvOutTag(r.result,r,st);
      h+='<div class="pvlane '+k+(x?' pvoff':'')+'" style="grid-row:'+(i+2)+'" aria-hidden="true"></div><div class="pvn'+(x?' pvoff':'')+'"'+at(1)+'><b>'+(i+1)+'. '+esc(r.name).replace(/([a-z0-9])(?=[A-Z])/g,'$1<wbr>').replace(/\.(?=[A-Za-z])/g,'.<wbr>')+'</b>'+(k==='info'?'':'<span class="pvr '+k+'">'+(bad?'&#10005; ':'&#10003; ')+r.result.word+'</span>')+'</div>';
      if(c4)h+=pvBox(r.before,{k:r.before.name||sa||ad.length?(bad?'bad':bt?'good':''):'',at:at(2),K:K,off:x,here:!!sa,code:sa?pvCode(sa,K,refs,sa.code):ad.length?'<span class="pvw"><code>'+ad.map(function(e){return e.lines.map(function(l){return pvInk(l.trim());}).join('<br>');}).join('<br>').split('<br>').slice(0,3).join('<br>')+'</code><span><code>'+esc(ad[0].file)+'</code></span></span>':'',tag:r.before.none?'':bt||AG,method:!!pvOwner(r.before.name).m})+pvArrow(k,at(3),x);
      h+=pvBox(r.value,{k:bad?'bad':'',at:at(c4?4:2),K:K,off:x,none:'Not read',here:!!sv,code:sv?pvCode(sv,K,refs,sv.code):vt&&!vt.not&&r.value.at?pvCode(r.value.at,K,refs):'',dash:!vt||!!vt.not,tag:r.value.none?'':vt?vt.not||vt:AG})+pvArrow(k,at(c4?5:3),x)
        +pvBox(r.result,{k:k,at:at(c4?6:4),K:K,off:x,code:pvCode(ck,K,refs,null,r.result.name.replace(/\(.*$/,'')),tag:rt||AG,method:true});});
    h+='</div>';}
  else{var W=String(where||'').split(':'),hi=pvStartBox(p.steps,where,p.cause),last=0,
      wide=Math.floor((1150/mx-54)/7.4),long=mx>5||p.steps.some(function(s){return s.text.length>130||(s.text.match(/`[^`]+`/g)||[]).some(function(c){return c.split(/\s/).some(function(w){return w.length>wide;});});}),VS=pvVisits(p.steps,st,E);
    h='<div class="pvp'+(long?' col':'')+'" style="--n:'+mx+'">'+p.steps.map(function(s,i){var f=s.ref?s.ref[0].split('/').pop():'',c=f.replace(/\.(java|kt)$/,''),
        seen=s.ref?st.seen.filter(function(x){return x.kind==='STOP'&&x.cls&&st.done(x)&&pvFrames(x).some(function(q){return q.c===c&&q.line>=+s.ref[1]&&q.line<=(s.to||+s.ref[1]);})&&(!E.length||x.n<E[0].n)&&x.n>=last;}).map(function(x){return x.n;}):[];
      // the steps are in the order they ran, so a pause before the previous step's is another visit; a place the program did
      // not reach is never "paused here"
      if(/\b(never|not|n't|without)\b[^.]{0,30}\b(reach|run|call|hit|enter|execut)/i.test(s.text))seen=[];if(seen.length)last=seen[0];
      var vis=VS[i];if(vis&&vis.at>0&&seen.indexOf(vis.at)>=0){seen=[vis.at];last=vis.at;}
      var row={name:'',result:{name:''}},vt=s.value?pvValueTag(s.value,row,st,vis?vis.at:null):null,ln=i===hi&&s.to&&src&&src.lines?src.lines[+W[1]-(src.from||1)]:refs&&s.ref?refs[f+':'+s.ref[1]]:null;
      if(vis&&!vt&&vis.at<0)vt={not:pvTag('a','read '+fvSteps(vis.read)+', the recording does not show for which of these steps')};
      if(s.value&&(!vt||vt.not))vt=pvOutTag(s.value,row,st,true)||(vt?vt.not:null);
      return '<div class="pvb'+(i===hi||i===mx-1?' bad':'')+(off(i)?' pvoff':'')+'">'+(i===hi?'<span class="pvhere">Starts here</span>':'')
        +'<span class="pvc"><span class="pvno">'+(i+1)+'</span>'+(c?pvPlace(f,c,s,seen,K,ln):'')+'</span><span class="pvt">'+fvLinks(fvNames(mdInline(s.text),K))+'</span>'+(s.value&&s.value.value!=null?'<span class="pvm">'+esc(s.value.name)+'</span><span class="pvv'+(String(s.value.value).length>18?' long':'')+'">'+esc(s.value.value)+'</span>':'')+(s.value&&s.value.text?'<span class="pvt">'+fvLinks(fvNames(mdInline(s.value.text),K))+'</span>':'')
        +(ln&&ln.trim()?'<span class="pvw"><code>'+pvInk(ln.trim())+'</code></span>':'')
        +'<span class="pvf">'+(vt||(seen.length?pvTag('o','paused here '+fvSteps(seen))+(s.value&&s.value.value!=null?' '+pvTag('a','the value'):''):AG))+'</span></div>';}).join('')+'</div>';}
  return '<div class="fvp pv" id="pv"><h3>What happened<span class="pvbtn"><button class="xbtn" onclick="return pvNext('+mx+')">'+(cur?'Next ('+cur+' of '+mx+')':'Step by step')+'</button></span></h3>'+h
    +'<p class="pvleg">Drawn from the answer of the '+esc(agT())+'. OBSERVED: found in the recording. AGENT: its own words'+(p.kind==='compare'?'; a dashed value is not confirmed for that case':'')+'.</p></div>';}
function pvNext(mx){var id=(M&&M.id)||'';if(PV_STEP.id!==id)PV_STEP={id:id,n:0};PV_STEP.n=PV_STEP.n+1>=mx?0:PV_STEP.n+1;draw(window.__T);return false;}

// ---- REC-235: the code as it was before the agent changed it. The lines at a place the agent names are read when it
// answers, so after a fix they are the changed file's, while the agent usually means the line it debugged: the fix
// itself was shown as "where it goes wrong". The recorded edit holds the file before the change. Which of the two is
// meant: the older, unless none of the words the agent wrote with the place are on that line and some are on the new one.
function pvOld(st,file){var e=edEntries(st.seen).filter(function(x){return x.file===file;});if(!e.length)return null;
  var o=/^(Edit|MultiEdit|Write)$/.test(e[0].tool)?edArg(D.steps[e[0].n-1],'originalFile'):null;
  return {lines:o==null||o==='null'||CV_CUT.test(o)?null:o.split('\n')};}
function pvPrefersNew(text,file,line,oldL,newL){if(newL==null)return false;if(oldL==null)return true;if(oldL.trim()===newL.trim())return false;
  var w={},hit=function(l){return Object.keys(w).filter(function(x){return new RegExp('\\b'+x.replace(/\$/g,'\\$')+'\\b').test(l);}).length;};
  String(text||'').split('\n').forEach(function(l){if(l.indexOf(file+':'+line)<0)return;l.replace(/`([^`]+)`/g,function(_,c){if(c.indexOf(file)<0)(c.match(/[A-Za-z_$][\w$]{2,}/g)||[]).forEach(function(x){w[x]=1;});return _;});});
  return !hit(oldL)&&hit(newL)>0;}
function pvSource(src,ref,t,st){var file=src?String(src.path||'').split('/').pop():ref?ref[0].split('/').pop():'',line=src?+src.highlightFrom:ref?+ref[1]:0,o=file&&line?pvOld(st,file):null;
  if(!o)return src;if(!o.lines)return src?Object.assign({},src,{moved:true}):src;
  var now=src&&src.lines?src.lines[line-(src.from||1)]:null,was=o.lines[line-1];if(pvPrefersNew(t,file,line,was,now))return Object.assign({},src,{changed:true});
  if(was==null)return src;var a=Math.max(1,line-5),b=Math.min(o.lines.length,line+5);
  return {path:src?src.path:file,from:a,lines:o.lines.slice(a-1,b),highlightFrom:line,highlightTo:line,old:true};}
function pvRefs(refs,t,st){if(!refs)return refs;var r={};Object.keys(refs).forEach(function(k){var m=k.match(/^(.+):(\d+)$/),o=m?pvOld(st,m[1]):null,was=o&&o.lines?o.lines[m[2]-1]:null;
    r[k]=!o?refs[k]:was!=null&&!pvPrefersNew(t,m[1],m[2],was,refs[k])?was:o.lines?refs[k]:null;});return r;}
// REC-237 (Ayan, 25 Dec 22:31: no performance problem, a switch to turn it off, nothing else affected): the one door from
// the Conclusion to the code above. Worked out once for each change of the recording or click on Step by step, not on
// every redraw; only once there is an answer, so nothing is done while the agent debugs. Turned off (Settings, sent as
// analysis.picture=false with the answer), or if anything here fails: no picture, no name links, the text as before.
var PV_MEMO={},PV_AT=/^\s*(?:\d+[.)]\s*|[-*]\s+)?(?:\*\*|__)?\s*starts at\b.*$/im;   // the line of the answer that names where it starts
// The picture's text: the section "What happened" of its own (the skill since 0.5.15), else inside "Root cause"
function pvPicture(p){if(p.happened==null)return pvSplit(p.cause);var q=pvSplit(p.happened);if(!q)return null;
  var c=String(p.cause).replace(PV_AT,''),i=c.search(/^\s*(?:\d+[.)]\s*)?(\*\*|__)?\s*deciding value/im),c0=(i<0?c:c.slice(0,i)).replace(/^\s*(?:\d+[.)]\s*)?(\*\*|__)?\s*in short\s*:?\s*(\*\*|__)?\s*:?[ \t]*/i,'');
  q.after=[i<0?'':c.slice(i).replace(/^\s*\d+[.)]\s*/,''),q.before,q.after].filter(function(x){return x&&x.trim();}).join('\n\n');q.before=c0.trim();return q;}
function pvParts(a,p,t,ref,st){LN.on={t:t,where:''};var m=PV_MEMO,k=[st.seen.length,st.seen.filter(function(s){return st.done(s);}).length,!!st.fin,!!(M&&M.live),PV_STEP.id,PV_STEP.n].join('|');
  var old=function(x){if(x&&x.src&&x.src.old)LN.on.where=x.where;return x;};if(m.d===D&&m.t===t&&m.k===k)return old(m.r);
  var r={src:a.source,refs:a.refs||null,K:{},pic:null,html:''};
  try{var s=pvSource(a.source,ref,p.cause,st),f=pvRefs(a.refs||null,t,st);r.src=s;r.refs=f;}catch(x){}
  r.where=r.src&&r.src.lines&&r.src.lines.length?String(r.src.path||'').split('/').pop()+':'+r.src.highlightFrom:(ref?ref[0].split('/').pop()+':'+ref[1]:'');
  old(r);if(a.picture!==false&&String(p.cause).length<=20000)try{var K=pvKnown(st),pic=pvPicture(p);if(pic)pic.cause=p.cause;var h=pic?pvDraw(pic,st,r.where,K,r.src,r.refs):'';r.K=K;r.pic=pic;r.html=h;}catch(x){}
  PV_MEMO={d:D,t:t,k:k,r:r};return r;}
var PV_DEC=/^\s*(?:\d+[.)]\s*)?(?:\*\*|__)?\s*deciding value/im;   // REC-276: no Evidence section: the value under Root cause, else folded away
// REC-277: the line about the regression test speaks of the test the agent wrote and names, when it wrote one: seen
// failing before the change or without it, or only passing after it
function fvNewTests(cv,t){if(!cv)return '';var add={};cv.files.forEach(function(f){if(f.test&&f.ops)f.ops.forEach(function(o){var m=o[0]==='+'&&/\b(?:void|fun)\s+([a-z_$][\w$]*)\s*\(/.exec(o[1]);if(m)add[String(f.file).replace(/\.(java|kt)$/,'')+'.'+m[1]]=1;});});
  var N=cv.cases.filter(function(c){return add[c.name]&&new RegExp('(^|[^\\w$])'+c.name.split('.').pop().replace(/\$/g,'\\$')+'(?![\\w$])').test(t);});if(!N.length)return '';
  var fl=cvFlips(cv),good=[],rest=[];N.forEach(function(c){var f=fl.filter(function(x){return x.name===c.name;})[0],w=cv.ctrlAfter.filter(function(x){return (x.fn||[]).indexOf(c.name)>=0;})[0],
      p=cv.before.filter(function(x){return x.k==='test'&&!x.ctrl&&(x.pn||[]).indexOf(c.name)>=0;})[0],n='<code>'+esc(c.name)+'</code> ',at=fvStepLink(c.c.s.n);
    if(f)good.push(n+'failed before the change '+fvStepLink(f.b)+', passed after it '+fvStepLink(f.a));
    else if(w&&c.ok)good.push(n+'failed without the change '+fvStepLink(w.s.n)+', passed with it '+at);
    else rest.push(n+(c.ok?(p?'passed before the change '+fvStepLink(p.s.n)+' and after it ':'passed after the change '):'failed after the change ')+at+(c.ok&&!p?'; no run without the change in this recording':''));});
  var L=good.concat(rest);return '<div class="fvlbl'+(good.length?' ok':'')+'">OBSERVED &#183; '+L.slice(0,3).join('; ')+(L.length>3?'; and '+(L.length-3)+' more':'')+'</div>';}
function fixVerify(t,st){var p=fvParts(t);if(!p)return null;var a=an(),A=agT(),
    ref=(function(){var at=String(p.cause).match(PV_AT),x=(at&&new RegExp(FV_REF.source).exec(at[0]))||new RegExp(FV_REF.source).exec(p.cause)||new RegExp(FV_REF.source).exec(t);return x?[x[2],x[3]]:null;})(),V=pvParts(a,p,t,ref,st),K=V.K,
    miss='<div class="fvmiss">The '+A+' didn&#39;t give one.</div>',has=function(x){return x!=null&&x.trim()!=='';},
    AG='<span class="tag agent">AGENT</span>',OB='<span class="tag obs">OBSERVED</span>',
    blk=function(title,tag,body){return '<div class="fvp"><h3>'+title+(tag?' '+tag:'')+'</h3>'+body+'</div>';},
    sub=function(title,tag,body){return '<div class="fvsub"><h4>'+title+' '+tag+'</h4>'+body+'</div>';},
    q=function(n,key,question,body){return '<section class="fvq"><div class="fvqh"><span class="fvn">'+n+'</span><span class="fvk">'+key+'</span><h2>'+question+'</h2></div>'+body+'</section>';},
    mdx=function(x){return fvLinks(fvNames('<div class="md">'+md(x)+'</div>',K));};
  // 1 · Understand
  var src=V.src,where=V.where,code;
  if(src&&src.lines&&src.lines.length)code='<div class="sub">'+esc(String(src.path||''))+' &#183; '+(src.old?'before the '+A+' changed it':src.changed?'after the change by the '+A:'as it was when the '+A+' answered; it may differ from the code that ran at the pause'+(src.moved?'. The '+A+' changed this file, so the line may have moved':''))+'</div><div class="src">'
    +src.lines.map(function(l,j){var n=(src.from||1)+j;return '<div class="'+(n>=src.highlightFrom&&n<=src.highlightTo?'hl':'')+'"><span class="ln">'+n+'</span>'+esc(String(l).replace(/\t/g,'    '))+'</div>'+(src.old&&n===+src.highlightTo?lnRow(String(src.path||'').split('/').pop(),n):'');}).join('')+'</div>';
  else code=ref?'<div class="fvmiss">Not captured'+(M&&M.live?'; '+fvLinks(esc(ref[0]+':'+ref[1]))+' opens the file as it is now':' ('+esc(ref[0]+':'+ref[1])+' was not found exactly once in the project)')+'.</div>':'<div class="fvmiss">The '+A+' named no File.java:line.</div>';
  // REC-234: with a picture, the opening lines, the picture, then the rest of the agent's words folded (nothing left out)
  var refs=V.refs,pic=V.pic,open=pic&&(pic.before||p.lead),
      u=(pic?(has(open)?'<div class="fvlead pvshort"><b class="pvk">In short</b>'+mdx(open)+'</div>':'')+V.html
            +(pic.kind==='path'&&has(pic.after)?blk('What proves it',AG,mdx(pic.after)):'')
            +'<details class="more pvall" data-k="pvall"><summary>The root cause as the '+A+' wrote it</summary><div class="fvp">'+(has(p.lead)?mdx(p.lead):'')+mdx(p.cause)+(has(p.happened)?mdx('#### What happened\n'+p.happened):'')+'</div></details>'
          :(has(p.lead)?'<div class="fvlead">'+mdx(p.lead)+'</div>':'')+blk('Root cause',AG,has(p.cause)?mdx(p.cause):miss)+(has(p.happened)?blk('What happened',AG,mdx(p.happened)):''))
       +blk('Where it starts'+(where?': <span class="fvw">'+fvLinks(esc(where),'full')+'</span>':''),OB,code)
       +blk('How the '+A+' knows',AG,!has(p.evidence)&&pic&&pic.kind!=='path'&&PV_DEC.test(p.cause)?mdx(String(p.cause).slice(String(p.cause).search(PV_DEC)).replace(/^\s*\d+[.)]\s*/,'')):has(p.evidence)?fvLinks(fvNames('<div class="md">'+md(fvWithLines(p.evidence,refs))+'</div>',K),'full'):miss);
  // 2 · Fix
  // REC-265: a fix that was applied is not a suggestion, and what the recording knows about its tests is said with it
  var cv=cvState(st),done=!!(cv&&cv.CE.length),flips=done?cvFlips(cv):[],B=fvSets(p.fix),
      seen=flips.length?'<div class="fvlbl ok">OBSERVED &#183; '+flips.slice(0,3).map(function(x){return '<code>'+esc(x.name)+'</code> failed before the change '+fvStepLink(x.b)+', passed after it '+fvStepLink(x.a);}).join('; ')+(flips.length>3?'; and '+(flips.length-3)+' more':'')+'</div>':'',
      wt=done&&cv.files.some(function(x){return x.test;});
  // the fix speaks of the old file or of the new one: its places stay as written (REC-300)
  var ln=LN.on;LN.on=null;
  var f=blk(done?'Fix applied':'Suggested fix',AG,(done?seen:'<div class="fvlbl">AGENT &#183; not verified by this report</div>')+(has(p.fix)?fvPutSets(fvLinks('<div class="md">'+fvFixApplied(B.text,st)+'</div>'),B.sets,K):miss))+edBlock(st);
  // 3 · Verify
  var R=fvRepro(st),copy=[],items=R.map(function(r){
      if(r.start){copy.push('# '+r.text);return '<li class="fvst">'+esc(r.text)+' '+fvStepLink(r.n)+'</li>';}
      if(r.bp){copy.push('# breakpoint: '+r.text);return '<li class="fvbp">Breakpoint: '+lnStep(esc(r.text),r.n)+' '+fvStepLink(r.n)+'</li>';}
      if(!r.cut)copy.push(r.cmd);
      return '<li><div class="fvwhat">'+esc(r.what)+'</div>'+r.reqs.map(function(x,j){return fvReqHtml(x,r.loop&&j===0?'repeated in a loop':'');}).join('')+fvVarsNote(r.vars)
        +(r.partial?'<div class="note">and a further request whose address is cut off in the recording</div>':'')
        +'<div class="fvout">'+esc(r.out)+(r.first?' &#183; <span class="fvfirst">'+esc(r.first)+'</span>':'')+' '+fvStepLink(r.n)
        +(r.bgn?' <span class="note">&#183; from the background output the '+esc(A)+' read, </span>'+fvStepLink(r.bgn):'')
        +(r.cut?' &#183; <span class="fvcut">command incomplete in the recording; not copied</span>':'')+'</div>'
        +'<details class="fvc"><summary>command</summary><pre class="fvcmd">'+esc(r.cmd)+'</pre></details></li>';});
  var rep=R.some(function(r){return !r.start&&!r.bp;})
      ?'<div class="fvnote small">Review before running: some of these requests change data.</div><ol class="fvrep">'+items.join('')+'</ol>'
       +'<div class="fvcopyrow"><button class="xbtn" onclick="return fvCopy(\'fvrepro\')">Copy all</button> <span class="note">complete commands only, in this order</span></div><pre id="fvrepro" hidden>'+esc(copy.join('\n'))+'</pre>'
      :(items.length?'<ol class="fvrep">'+items.join('')+'</ol>':'')+'<div class="fvmiss">No request or build command was recorded.</div>';   // launch and breakpoints still listed
  LN.on=ln;
  var nrec=R.filter(function(r){return !r.start&&!r.bp;}).length;
  var v=blk('How to check',AG,has(p.check)?fvLinks(fvNames('<div class="md">'+md(p.check)+'</div>',K),'full')+fvLinks(fvChecked(p.check,R.filter(function(r){return r.reqs;}))):miss)
       +blk(wt||flips.length?'Regression test':'Suggested regression test',AG,has(p.test)?(fvNewTests(cv,p.test)||seen||'<div class="fvlbl">AGENT &#183; execution not verified by this report</div>')+mdx(p.test):miss)
       +blk('Reproduce the problem: as recorded',OB,R.length?'<details class="more fvrd" data-k="fvrep"><summary>Show the '+R.length+' recorded step'+(R.length>1?'s':'')+(nrec?' ('+nrec+' command'+(nrec>1?'s':'')+')':'')+', in order</summary>'+rep+'</details>':rep);
  LN.on=null;
  return '<div class="fv"><div class="fvnote">'+(done?'<b>Review the change:</b> the fix and its tests come from the '+A+'. This report shows what was recorded; it does not judge whether the fix is right.':'<b>Review before applying:</b> the proposed fix and regression test come from the '+A+'. This report does not check whether they are correct.')+'</div>'
    +q(1,'Understand','Why did the problem happen?',u)+q(2,'Fix','What should I change?',f)+q(3,'Verify','How can I check that the change works?',v)+'</div>';}
function dtitle(s){var t=s.title||'',k=akind(s),tool=s.tool||'',A=AgT();if(!k)return t;
  if(k==='ed'){var ch=s.args&&s.args.Changed;return ch?A+' changed '+ch+' with a command: '+t.replace(/^(Shell|PowerShell|Monitor)(: | command$)/,''):A+' changed code: '+t;}
  if(k==='cmd'){var c=t.replace(/^(Shell|PowerShell|Monitor)(: | command$)/,'');return c?A+' ran: '+c:A+' ran a command';}
  if(tool==='Read')return A+' read: '+t.replace(/^Read /,'');
  if(tool==='Grep')return A+' searched: '+t.replace(/^Search for /,'');
  if(tool==='Glob')return A+' found files: '+t.replace(/^Find files /,'');
  if(tool==='LSP')return A+' used the language server: '+t.replace(/^LSP ?/,'');
  var sm=/^Set (\d+) breakpoints(:.*)?$/.exec(t),mx=sm&&bpMix(s);
  if(mx&&mx.lp)return mx.bp?'Set '+mx.bp+' breakpoint'+(mx.bp>1?'s':'')+', '+mx.lp+' logpoint'+(mx.lp>1?'s':'')+(sm[2]||'')
    :'Set '+mx.lp+' logpoint'+(mx.lp>1?'s':'')+(sm[2]||'')+" (don't pause)";
  if(k==='bpx'&&lpRemovedOnly(s))return t.replace(/^Remove breakpoints?\b/,function(w){return /s$/.test(w)?'Remove logpoints':'Remove logpoint';});
  if(k==='lp'&&/^Set breakpoint/.test(t))return t.replace(/^Set breakpoint/,'Set logpoint')+(/\(doesn't pause\)/.test(t)?'':" (doesn't pause)");
  if(k==='ob'&&!/^IntelliJ\b/.test(t))return 'IntelliJ: '+t;
  return t;}
var ACT_RX=/^(IntelliJ launch: |Build before launch: |Project build|Indexing \(IntelliJ)/;
function actKind(s){return !ACT_RX.test(s.title)?'':/^IntelliJ launch/.test(s.title)?'launch':/^Indexing/.test(s.title)?'indexing':'build';}
function launchNow(st){var L=st.seen,T=st.T,call=null,i;
  // The agent's launch call: a LAUNCH step with its tool (an open call has no details yet, so: any LAUNCH step that is not
  // the debugger's own "Debug session started")
  for(i=L.length-1;i>=0;i--)if(L[i].kind==='LAUNCH'&&(agentCall(L[i])||!/^Debug session started/.test(L[i].title))){call=L[i];break;}
  var since=call?call.start:-1,acts=L.filter(function(s){return actKind(s)&&(s.start>=since||!st.done(s));}),
    open=function(k){return acts.filter(function(s){return actKind(s)===k&&!st.done(s);}).pop();},
    last=function(k){return acts.filter(function(s){return actKind(s)===k;}).pop();},
    bo=open('build'),io=open('indexing'),lo=open('launch'),callOpen=call&&!st.done(call);
  if(!bo&&!io&&!lo&&!callOpen)return null;
  var cfg=(lo||last('launch')||{title:''}).title.replace(/^IntelliJ launch: /,'').replace(/ \([^)]*\)$/,'')||(call&&call.args.configurationName)||'',rows=[];
  if(callOpen)rows.push([AgT(),'Waiting for the launch result \u00b7 '+dur(T-call.start)]);
  else if(call&&call.status==='FAILED'){var er=(call.reader||[]).filter(function(l){return /^Error: /.test(l);})[0];
    rows.push([AgT(),'Its launch call ended after '+dur(call.ms)+(er?' ('+er.slice(7)+')':'')+'; IntelliJ went on']);}
  var ll=lo||last('launch');
  rows.push(['IntelliJ',lo?'Launch scheduled '+dur(T-lo.start)+' ago, not started yet':ll?(ll.reader&&ll.reader[0]||ll.title):'No launch reported by IntelliJ yet']);
  var bl=bo||last('build');
  rows.push(['Build',bo?'Running for '+dur(T-bo.start)+' \u00b7 no further progress reported':bl?(bl.reader&&bl.reader[0]||bl.title):'No build reported']);
  if(io)rows.push(['Indexing','Running for '+dur(T-io.start)]);
  var ds=L.filter(function(s){return s.kind==='LAUNCH'&&!agentCall(s)&&/^Debug session started/.test(s.title)&&s.start>=since;}).pop();
  rows.push(['Debugger',ds?'Debug session started '+dur(T-ds.start)+' ago':'Not started yet']);
  var le=null;L.forEach(function(s){if(st.done(s)&&(!le||s.end>=le.end))le=s;});
  if(le)rows.push(['Last event',le.title+' \u00b7 '+dur(T-le.end)+' ago']);
  var what=bo?'IntelliJ is building before the debug session'+(cfg?' of '+cfg:''):io?'IntelliJ is updating its indexes':lo?'IntelliJ is launching '+cfg:'Starting the debug session'+(cfg?': '+cfg:'');
  return {c:'work',chip:bo?'BUILDING':io?'INDEXING':lo?'LAUNCHING':'STARTING',live:1,what:what,why:'',rows:rows};}
function lifeOf(st){var L=st.seen;
  for(var i=L.length-1;i>=0;i--){var s=L[i],mg=msgOf(s);if(agentCall(s))return null;if(!mg)continue;
    var text=(s.reader||[]).join(' ').replace(/\s+/g,' '),now=fresh(st,i);
    if(mg.you)return {c:'work',chip:'AGENT WORKING',live:1,what:AgT()+' received your message',why:'No tool call for '+dur(st.idle)+'.'};
    if(mg.failed)return {c:'done',chip:'TURN FAILED',what:'The turn of the '+agT()+' failed',why:text};
    if(mg.permission)return {c:'wait',chip:'NEEDS YOU',live:now?1:0,still:!now,what:AgT()+' is waiting for your permission',why:text};
    // REC-132: an update while its own background task runs: the agent is waiting for that task, not for you
    if(mg.interim)return {c:'work',chip:'WAITING FOR ITS TASK',live:1,what:AgT()+' is waiting for its background task',why:text};
    // One state, one name (Ayan, 2 Dec 14:08, v0.3-36): the live view says AGENT (CLAUDE) ANSWERED like the report written
    // at that answer, not YOUR TURN; it blinks while the answer is the newest thing, for 2 minutes at most.
    return {c:'done',chip:'AGENT ANSWERED',label:AgT().toUpperCase()+' ANSWERED',live:now?1:0,still:!now,what:AgT()+' answered at '+clk(s.start),why:isIJ()?'Reply in its terminal, or click Stop Recording to end the recording.':'Reply in its terminal, or end the investigation.'};}
  return null;}
function nowLine(st){
  var bpl=Object.keys(st.bps).join(' or ')||'its breakpoints';
  if(st.fin){var oc=D.outcome;
    // Agent Debug Recorder for IntelliJ (Ayan, 1 Dec 22:57; report/ORIGIN.md): a report written at the agent's answer is
    // "agent answered", not finished: only Stop Recording (End Investigation before v0.3-40, Mark as Finished before
    // v0.3-38) or another conversation ends it, with a last step saying so ("Recording stopped (" since v0.3-40).
    if(isIJ()&&oc==='FINISHED'&&!D.steps.some(function(s){return /^(Investigation ended|Recording stopped) \(/.test(s.title);}))
      {var dt=debugTimes();   // fix3b: REC-131's "Debugged in ..." where the report shows it, the top bar
      return {c:'done',chip:'AGENT ANSWERED',label:AgT().toUpperCase()+' ANSWERED',what:dt?debugLine(dt):'As of the answer of the '+agT()+' at '+clk(D.finish),why:'The report is written again if you reply to the '+agT()+' in the same conversation.'};}
    if(oc==='STOPPED')return {c:'done',chip:'STOPPED',what:'Stopped in Eclipse and cleaned up',why:'The agent\'s breakpoints were removed and its launch stopped.'};
    if(oc&&oc!=='FINISHED')return {c:'done',chip:'ENDED',what:'Ended without the agent finishing it',why:(D.cleanup[0]||(isIJ()?String(D.conclusion||''):'Cleaned up automatically.'))};
    {var dt2=isIJ()?debugTimes():null;   // fix3b: after Stop Recording, the debugging and the recording (REC-131)
    return {c:'done',chip:'FINISHED',what:dt2?debugLine(dt2):'',why:''};}}   // the badge says it all; the Conclusion has the result
  if(isIJ()){var lnow=launchNow(st);if(lnow)return lnow;}
  var c=st.cur;
  if(c){
    if(isShell(c))return {c:'work',chip:'SHELL',live:1,what:AgT()+' is running a command: '+c.title.replace(/^(Shell|PowerShell|Monitor): /,''),
      why:'Running for '+dur(st.T-c.start)+(st.program==='paused'?' \u00b7 the program is paused at '+st.where:'')+'. Shell commands run outside the debugger.'};
    if(isLocal(c))return {c:'work',chip:'AGENT',live:1,what:AgT()+' is working outside the debugger: '+c.title,
      why:'For '+dur(st.T-c.start)+(st.program==='paused'?' \u00b7 the program is paused at '+st.where:'')+'.'};
    if(c.kind==='STOP')return {c:'wait',chip:'WAITING',live:1,what:st.pauses.length?'Program running, waiting for the next pause':'Program running, waiting for the first pause',
      why:'It pauses when the code reaches a breakpoint ('+bpl+'). Waiting '+dur(st.T-c.start)+'.'};
    if(c.kind==='BREAKPOINT')return {c:'work',chip:'SETTING UP',live:1,what:c.title,why:c.args.purpose?'Why: '+c.args.purpose:''};
    if(c.kind==='LAUNCH')return {c:'work',chip:'STARTING',live:1,what:isIJ()?'Starting the debug session'+(c.args.configurationName?': '+c.args.configurationName:''):'Starting '+D.title+' in debug mode',why:'Starting for '+dur(st.T-c.start)+'.'};
    if(c.kind==='INSPECT')return {c:'paused',chip:'PAUSED',live:1,what:'Reading '+(c.args.path||'a variable')+' at '+st.where,why:'The program stays paused while the agent looks.'};
    if(c.kind==='STEP')return {c:'work',chip:'RESUMING',live:1,what:'Resuming the program',why:c.args.purpose?'Why: '+c.args.purpose:''};
    if(c.kind==='CLEANUP')return {c:'work',chip:'FINISHING',live:1,what:'Finishing and cleaning up',why:''};
    return {c:'work',chip:'WORKING',live:1,what:c.title,why:c.args.purpose?'Why: '+c.args.purpose:'Running for '+dur(st.T-c.start)+'.'};
  }
  if(!st.seen.length)return {c:'work',chip:'STARTED',live:1,what:'The agent is planning its first step',why:''};
  if(isIJ()){var lc=lifeOf(st);if(lc)return lc;
    // The agent (Claude Code) reports no Esc: after a while without any event, say so instead of "working" for ever (v0.3-16)
    if(st.idle>=IDLE_UNKNOWN&&st.program!=='paused')return {c:'wait',chip:'NO ACTIVITY',what:'No agent activity for '+dur(st.idle),
      why:'The agent may still be thinking, or it was interrupted (Esc), which the '+agT()+' does not report. Stop Recording ends the recording.'};}
  if(st.program==='paused')return {c:'paused',chip:'PAUSED',what:'Paused at '+st.where+'. The agent is reading what it found',why:'No tool call for '+dur(st.idle)+'.'};
  return {c:'work',chip:'AGENT WORKING',what:'The agent is working on its next step',why:'No tool call for '+dur(st.idle)+(st.program==='running'?'. Program running.':'.')};
}
// ---------- pieces ----------
var CC=[["#2563eb","#dbeafe","#1e3a8a"],["#db2777","#fce7f3","#831843"],["#d97706","#fef3c7","#78350f"],["#0d9488","#ccfbf1","#134e4a"],["#16a34a","#dcfce7","#14532d"],["#ea580c","#ffedd5","#7c2d12"],["#4f46e5","#e0e7ff","#312e81"]];
function lanesOf(P){var L=[];P.forEach(function(p){if(L.indexOf(p.cls)<0)L.push(p.cls);});return L;}
function colour(i){var c=CC[i%CC.length];return '--cc:'+c[0]+';--ct:'+c[1]+';--cd:'+c[2]+';--ck:'+c[0]+'33';}
function laneColour(st,cls){return colour(Math.max(0,lanesOf(st.pauses).indexOf(cls)));}
function rootIdx(st){if(!st.fin)return -1;var r=an().rootCause;if(!r||!r.file)return -1;
  var cls=String(r.file).split(/[\/\\]/).pop().replace(/\.java$/,''),m=String(r.lines).match(/(\d+)(?:\s*-\s*(\d+))?/),P=st.pauses,best=-1;
  if(!m)return -1;var ln=+m[1],hi=m[2]?+m[2]:ln;
  P.forEach(function(p,i){if(p.cls===cls&&p.line>=ln&&p.line<=hi)best=i;});if(best>=0)return best;   // the last pause inside the named lines
  P.forEach(function(p,i){var d=Math.abs(p.line-ln);if(p.cls===cls&&d<=15&&(best<0||d<Math.abs(P[best].line-ln)))best=i;});return best;}
function isRoot(st,p){var i=rootIdx(st);return i>=0&&st.pauses[i]===p;}
function rootLine(){var r=an().rootCause;return r&&r.lines?String(r.lines):'';}
function moveKind(a,b){ // what the second pause is, seen from the first
  if(a.cls===b.cls&&a.method===b.method)return ['step','next line, same method'];
  var inA=a.frames.slice(1).some(function(f){return f.indexOf(b.cls+'.'+b.method+':')===0;});
  if(inA)return ['ret','back in '+b.cls+'.'+b.method];
  var inB=b.frames.slice(1).some(function(f){return f.indexOf(a.cls+'.'+a.method+':')===0;});
  if(inB)return ['call','called from '+a.method+'()'];
  return ['next','next pause'];}
var pathMode='pauses';
function setMode(m){pathMode=m;draw(window.__T||0);return false;}

function callMap(st){
  var P=st.pauses;
  var lg=isIJ()?(lpItems(st)||[]).filter(function(e){return e.log;}).length:0,lgNote=lg?'<div class="cpmore">'+lg+' logpoint box'+(lg>1?'es':'')
    +' of the Pauses view '+(lg>1?'are':'is')+' not here: IntelliJ gives no call path for a logpoint hit.</div>':'';   // REC-209
  if(!P.length)return '<div class="map"><div class="empty">'+(lg?'No pause: the program only logged ('+lg+' logpoint box'+(lg>1?'es':'')+' in the Pauses view). IntelliJ gives no call path for a logpoint hit.':'No pause yet. The call path appears with the first pause.')+'</div></div>';
  var root={k:'',kids:[]};
  P.forEach(function(p,i){var fr=p.frames.map(function(f){return f.trim();}).filter(function(f){return /:\d+$/.test(f);}).map(frameOf).filter(Boolean).reverse();
    var node=root;fr.forEach(function(f,j){var k=f.cls+'.'+f.method+':'+f.line,c=node.kids.filter(function(x){return x.k===k;})[0];
      if(!c){c={k:k,f:f,kids:[],pause:null};node.kids.push(c);}if(j===fr.length-1)c.pause=i;node=c;});});
  var h='';
  (function walk(n,d){n.kids.forEach(function(c){
    if(c.pause!==null){var i=c.pause,p=P[i],cur=st.program==='paused'&&i===P.length-1&&!st.fin,rt=isRoot(st,p);
      h+='<div class="cp hit'+(cur?' cur':'')+(rt?' root':'')+(openId==='p'+i?' sel':'')+'" style="--d:'+d+';'+laneColour(st,p.cls)+'" data-o="p'+i+'" onclick="openD(\'p'+i+'\')"><span class="cpn">'+(i<9?'0':'')+(i+1)+'</span><span class="cpk">'+esc(c.k)+'</span>'
        +(rt?'<span class="here" style="--cc:#b91c1c">ROOT CAUSE &#183; AGENT</span>':cur?'<span class="ldot" style="--d:var(--cc)"></span><span class="here">PAUSED HERE</span>':'<span class="cps">pause '+(i+1)+'</span>')+'</div>';}
    else h+='<div class="cp" style="--d:'+d+'"><span class="cpk">'+esc(c.k)+'</span><span class="cps">in the call stack, no pause here</span></div>';
    walk(c,d+1);});})(root,0);
  var more=P.map(function(p){return (p.frames.join(' ').match(/\((\d+) more\)/)||[])[1];}).filter(Boolean)[0];
  return '<div class="map cpl">'+lgNote+(more?'<div class="cpmore">&#8942; '+more+' more frames above, not read</div>':'')+h+'<div class="leg"><span style="color:var(--muted)">dashed = the program passed through, no pause there &#183; solid = paused here &#183; indented = called by the line above</span></div></div>';
}
// REC-199 (Ayan, 9 Dec 02:17-02:20, mockup runtime-sequence-values): under each pause, up to two values ("+N" more, all
// on hover): green with a tick what the agent checked there, grey italic the variables when it paused if it checked
// nothing. Drawn after the lines, on the panel colour, so a line never crosses them. IntelliJ recordings.
function rsVals(st,p){var pc=tlChecks(st).by[p.n];
  if(pc)return {k:'chk',items:[].concat.apply([],pc).map(function(q){return q.code+' \u2192 '+tlValue(String(q.value)).v;})};
  var vs=tlVars(p);return vs.length?{k:'var',items:vs.map(function(r){return r[0]+' = '+r[1];})}:null;}
// The text starts under the box's left edge. With one lane it moves left as far as the drawing's edge when it needs
// the room (9 Dec 02:50: one lane cut "region=EAST]" with room to spare); with more lanes it stays under its box.
function rsValSvg(st,p,cx,y,W,out,one){var v=isIJ()?rsVals(st,p):null;if(!v)return;var max=Math.floor(((one?W:W-cx+66)-12)/6.4),more=v.items.length-2;
  var cut=function(t){return t.length>max?t.slice(0,max-1)+'\u2026':t;};
  var lines=v.items.slice(0,2).map(function(t,i){return cut((v.k==='chk'?(i===0?'\u2713 ':'  '):'')+t);});
  var w=Math.max.apply(null,lines.map(function(t){return t.length;}))*6.4+8,x0=one?Math.max(6,Math.min(cx-66,W-3-w)):cx-66;out.kinds[v.k]=1;
  var g='<g class="rsv '+v.k+'"><title>'+esc((v.k==='chk'?'Checked by the '+agT()+':\n':'Variables when it paused (the '+agT()+' checked nothing here):\n')+v.items.join('\n'))+'</title>'
    +'<rect x="'+(x0-3)+'" y="'+(y+3)+'" width="'+w+'" height="'+(lines.length*12+5)+'" rx="3"/>';
  lines.forEach(function(t,i){g+='<text x="'+x0+'" y="'+(y+13+i*12)+'">'+esc(t)+(i===lines.length-1&&more>0?' <tspan class="more">+'+more+'</tspan>':'')+'</text>';});
  out.push(g+'</g>');}
// REC-209 (Ayan, 10 Dec 10:30-10:48, mockup logpoints-in-report-v4): logpoint hits in the Runtime sequence, in the same
// diagram as the pauses and in time order. A pause is a solid box with an orange-yellow band (PAUSED, the Timeline's
// "pause" colour), logpoint hits a dashed box with a logpoint-red band (LOGGED); hits in a row at the same line are one
// box with their count; under it what the first hit printed, the parts that differ between the hits of that logpoint in
// bold red; between boxes the time since the box before; after a logpoint's last hit, while it was still set, a note that
// it was not hit again. The hits come from IntelliJ's own logpoint event, kept by the recorder with each step
// (LogpointHits). A run without logpoint hits is drawn as before (mapPauses).
function lpHits(st){var out=[];st.seen.forEach(function(s){var j=s.args&&s.args.LogpointHits;if(!j)return;
    if(s._lph===undefined){try{s._lph=JSON.parse(j).hits||[];}catch(x){s._lph=[];}}
    s._lph.forEach(function(h){var t=h.t-T0,pl=String(h.p||'');if(t>st.T)return;
      out.push({t:t,p:pl,c:h.c||pl.split(':')[0].replace(/\.\w+$/,''),m:h.m||'',l:h.l||+(pl.split(':').pop())||0,x:String(h.x||''),y:!!h.y});});});
  out.sort(function(a,b){return a.t-b.t;});return out;}
// Pauses and logpoint hits in time order. Between pauses, hits are grouped: the same place in a row is one group, and a
// short sequence of places repeated (a loop: line 33, line 29, line 33, line 29, ... once per product; run of 10 Dec
// 11:36, 32 hits) is one group per place, the hits of each turn in its own group, marked as alternating ×N.
function lpItems(st){var H=lpHits(st);if(!H.length)return null;
  var A=st.pauses.map(function(p){return {t:p.start,p:p};}).concat(H.map(function(h){return {t:h.t,h:h};}));
  A.sort(function(a,b){return a.t-b.t;});var E=[],run=[];
  var grp=function(h){return {log:true,place:h.p,cls:h.c,method:h.m,line:h.l,start:h.t,end:h.t,hits:[h]};};
  var flush=function(){var i=0;while(i<run.length){var best=null;
      for(var k=1;k<=4&&i+2*k<=run.length;k++){var r=1;
        while(i+(r+1)*k<=run.length&&run.slice(i+r*k,i+(r+1)*k).every(function(h,j){return h.p===run[i+j].p;}))r++;
        if(r>=2&&(!best||r*k>best.r*best.k))best={k:k,r:r};}
      if(!best){E.push(grp(run[i]));i++;continue;}
      var G=[];for(var j=0;j<best.k;j++)G.push(grp(run[i+j]));
      for(var m=1;m<best.r;m++)for(var j2=0;j2<best.k;j2++){var h=run[i+m*best.k+j2],g=G[j2];g.hits.push(h);g.end=h.t;}
      if(best.k>1)G.forEach(function(g,j){g.loop={k:best.k,r:best.r,at:j};});
      E.push.apply(E,G);i+=best.k*best.r;}
    run=[];};
  A.forEach(function(a){if(a.p){flush();E.push({p:a.p,start:a.p.start,end:a.p.end==null?a.p.start:a.p.end,cls:a.p.cls});return;}run.push(a.h);});
  flush();return E;}
function lpTokens(x){return x.match(/[A-Za-z0-9_\-]+|[^A-Za-z0-9_\-]+/g)||[];}
// Per logpoint (place): the token positions whose text differs between its hits (only when all hits split alike)
function lpDiff(E){var by={},out={};E.forEach(function(e){if(e.log)(by[e.place]=by[e.place]||[]).push.apply(by[e.place],e.hits);});
  Object.keys(by).forEach(function(k){var T=by[k].map(function(h){return lpTokens(h.x);}),n=T[0].length,d={};
    if(T.length<2||T.some(function(t){return t.length!==n;}))return;
    for(var i=0;i<n;i++)if(/[A-Za-z0-9]/.test(T[0][i])&&T.some(function(t){return t[i]!==T[0][i];}))d[i]=1;out[k]=d;});
  return out;}
// When each place's breakpoint or logpoint was removed (what IntelliJ reported), relative time
function lpRemoved(st){var r={};st.seen.forEach(function(s){(s.reader||[]).forEach(function(l){var m=/^\s*Breakpoint removed: (\S+:\d+)/.exec(l);
    if(m&&r[m[1]]===undefined)r[m[1]]=s.end!=null?s.end:s.start;});});return r;}
// One box per row, so the text may use the drawing's width: it starts under its box and moves left when it needs room.
function lpValSvg(e,cx,y,W,out,one,diff){var max=Math.floor((W-12)/6.4)-(e.hits.length>1?4:0),d=diff[e.place]||{},tk=lpTokens(e.hits[0].x),lines=[[]],len=[8],cut=false;
  // "printed " then the tokens over at most two lines
  tk.forEach(function(t,i){if(cut)return;var L=lines.length-1;if(len[L]+t.length>max){if(L===1){cut=true;return;}
      // carry the words after the line's last space to the next line, so "->" or a key is not split
      var sp=-1;lines[0].forEach(function(x,q){if(/\s/.test(x[0]))sp=q;});var moved=sp>0&&sp<lines[0].length-1?lines[0].splice(sp+1):[];
      if(sp>0&&moved.length)lines[0].splice(sp,1);len[0]=8+lines[0].reduce(function(n,x){return n+x[0].length;},0);
      lines.push(moved);len.push(moved.reduce(function(n,x){return n+x[0].length;},0));L=1;if(/^\s+$/.test(t))return;}
    lines[L].push([t,!!d[i]]);len[L]+=t.length;});
  var w=Math.min(max,Math.max(len[0],len[1]||0)+(cut?1:0))*6.4+8,x0=Math.max(6,Math.min(cx-66,W-3-w-(e.hits.length>1?26:0))),more=e.hits.length-1;out.kinds.lg=1;
  var tip=e.hits.slice(0,40).map(function(h){return h.x;}).join('\n')+(e.hits.length>40?'\n… '+(e.hits.length-40)+' more':'');
  var g='<g class="rsv lg"><title>'+esc('Printed by the logpoint at '+e.place+(e.hits.length>1?' ('+e.hits.length+' hits)':'')+':\n'+tip)+'</title>'
    +'<rect x="'+(x0-3)+'" y="'+(y+3)+'" width="'+w+'" height="'+(lines.length*12+5)+'" rx="3"/>';
  lines.forEach(function(L,i){g+='<text x="'+x0+'" y="'+(y+13+i*12)+'">'+(i===0?'<tspan class="pr">printed </tspan>':'')
    +L.map(function(t){return t[1]?'<tspan class="dif">'+esc(t[0])+'</tspan>':esc(t[0]);}).join('')
    +(i===lines.length-1&&cut?'…':'')+(i===lines.length-1&&more>0?' <tspan class="more">+'+more+'</tspan>':'')+'</text>';});
  out.push(g+'</g>');}
function map(st){var E=isIJ()?lpItems(st):null;return E?mapMixed(st,E):mapPauses(st);}
function mapMixed(st,E){
  var P=st.pauses,W=440,RV=[];RV.kinds={};var diff=lpDiff(E),rem=lpRemoved(st);
  var L=[];E.forEach(function(e){if(L.indexOf(e.cls)<0)L.push(e.cls);});
  var n=L.length,lw=Math.min(190,(W-20)/n-12),y0=62,dy=118,bw=132,bh=34;
  // lane colours without CC's two oranges: orange-yellow means "paused" in this drawing
  var MIX=[0,1,3,4,6],x=function(c){return 10+(L.indexOf(c)+.5)*((W-20)/n);},lc=function(c){return colour(MIX[Math.max(0,L.indexOf(c))%MIX.length]);};
  var tail=st.program==='running'&&!st.fin,H=y0+E.length*dy+(tail?16:0)+(st.fin?6:0);
  var sv='<svg viewBox="0 0 '+W+' '+H+'" style="--svgw:'+W+'px">',kinds={},live=isIJ()&&M&&M.live;
  L.forEach(function(c,k){var cx=x(c),cur=st.program==='paused'&&!st.fin&&P.length&&P[P.length-1].cls===c&&!E[E.length-1].log;
    sv+='<g class="lane'+(cur?' cur':'')+'" style="'+lc(c)+'"><rect x="'+(cx-lw/2)+'" y="4" width="'+lw+'" height="26" rx="7"/><text x="'+cx+'" y="22" text-anchor="middle"'+(c.length*7.4>lw-10?' textLength="'+(lw-12)+'" lengthAdjust="spacingAndGlyphs"':'')+'>'+esc(c)+'</text></g><path class="guide" d="M'+cx+' 30V'+H+'"/>';});
  E.forEach(function(e,i){var cx=x(e.cls),y=y0+i*dy,k,p=e.p;
    if(i===0){k=['entry',e.log?'first hit':'first pause'];sv+='<g class="e-entry"><path class="ln" d="M'+cx+' 32V'+(y-15)+'"/><text class="lb" x="'+(cx+6)+'" y="'+(y-18)+'">'+k[1]+'</text></g>';}
    else{var a=E[i-1],ax=x(a.cls),ay=y0+(i-1)*dy;k=!a.log&&!e.log?moveKind(a.p,p):e.loop&&a.loop&&e.loop.at===a.loop.at+1?['loop','alternating \u00d7'+e.loop.r]:['next','+'+dur(Math.max(0,e.start-a.end))];var mid=ay+bh+30;
      var sy=ay+bh+(!a.log&&isRoot(st,a.p)?20:0);var d=ax===cx?'M'+cx+' '+sy+'V'+(y-15):'M'+ax+' '+sy+'V'+mid+'H'+cx+'V'+(y-15);
      var right=cx<W/2||ax>cx;var tx=ax===cx?cx+6:(right?cx+6:cx-6),anchor=(ax===cx||right)?'start':'end';
      sv+='<g class="e-'+k[0]+'"><path class="ln" d="'+d+'"/><text class="lb" x="'+tx+'" y="'+(mid+14)+'" text-anchor="'+anchor+'">'+esc(k[1])+'</text></g>';}
    if(k[0]==='loop')kinds.loop=1;else if(k[0]!=='next'||!/^\+/.test(k[1]))kinds[k[0]]=k[1].replace(/ [A-Z]\w*\.\w+$/,' the caller');else kinds.gap=1;
    var band=e.log?'LOGGED · '+clk10(e.start)+(e.hits.length>1?'–'+clk10(e.end):''):'PAUSED · '+clk10(e.start);
    sv+='<g class="band '+(e.log?'bl':'bpz')+'"><rect x="'+(cx-bw/2)+'" y="'+(y-13)+'" width="'+bw+'" height="12" rx="3"/><text x="'+(cx-bw/2+6)+'" y="'+(y-4)+'">'+band+'</text></g>';
    if(e.log){var file=e.place.replace(/:\d+$/,''),click=live?' onclick="return tlOpen(event,\''+esc(file).replace(/'/g,'')+'\',\''+e.line+'\','+(st.seen.filter(function(x){return x.start<=e.start;}).pop()||{n:0}).n+')"':'';
      sv+='<g class="box lg'+(live?'':' nolink')+'" style="'+lc(e.cls)+'"'+click+'><title>'+esc('Logpoint at '+e.place+(e.hits.length>1?': '+e.hits.length+' hits in a row':'')+(live?'. Click to open it in the editor.':''))+'</title><rect x="'+(cx-bw/2)+'" y="'+y+'" width="'+bw+'" height="'+bh+'" rx="6"/>'
        +'<text class="n" x="'+(cx-bw/2+7)+'" y="'+(y+13)+'">'+(i<9?'0':'')+(i+1)+'</text><text class="l" x="'+(cx+bw/2-7)+'" y="'+(y+13)+'" text-anchor="end">line '+e.line+(e.hits.length>1?' ×'+e.hits.length:'')+'</text>'
        +'<text class="m" x="'+(cx-bw/2+7)+'" y="'+(y+28)+'">'+esc(e.method?e.method+'()':e.place)+'</text></g>';
      lpValSvg(e,cx,y+bh,W,RV,n===1,diff);return;}
    var pi=P.indexOf(p),cur=st.program==='paused'&&pi===P.length-1&&!st.fin,root=isRoot(st,p);
    sv+='<g class="box'+(cur?' cur':'')+(root?' root':'')+(openId==='p'+pi?' sel':'')+'" style="'+lc(p.cls)+'" data-o="p'+pi+'" onclick="openD(\'p'+pi+'\')"><rect x="'+(cx-bw/2)+'" y="'+y+'" width="'+bw+'" height="'+bh+'" rx="6"/>'
      +'<text class="n" x="'+(cx-bw/2+7)+'" y="'+(y+13)+'">'+(i<9?'0':'')+(i+1)+'</text><text class="l" x="'+(cx+bw/2-7)+'" y="'+(y+13)+'" text-anchor="end">line '+p.line+'</text>'
      +'<text class="m" x="'+(cx-bw/2+7)+'" y="'+(y+28)+'">'+esc(p.method)+'()</text></g>';
    rsValSvg(st,p,cx,y+bh+(root?22:0),W,RV,n===1);
    if(root){var pt='ROOT CAUSE'+(rootLine()&&rootLine()!==String(p.line)?' · LINE '+rootLine():' · AGENT'),pw=Math.max(bw,pt.length*6.6+16);
      sv+='<g class="pill"><rect x="'+(cx-pw/2)+'" y="'+(y+bh+4)+'" width="'+pw+'" height="15" rx="7"/><text x="'+cx+'" y="'+(y+bh+15)+'" text-anchor="middle">'+esc(pt)+'</text></g>';}});
  // A logpoint not hit again while the program went through a logpoint it had passed before this one's last hit (the
  // same way again, without it): said at that box, in its own lane, while it was still set. Only what was seen.
  var lastOf={},firstOf={};E.forEach(function(e,i){if(e.log){lastOf[e.place]=i;if(firstOf[e.place]===undefined)firstOf[e.place]=i;}});
  Object.keys(lastOf).forEach(function(pl){var i=lastOf[pl],e=E[i],j=-1;
    for(var q=i+1;q<E.length;q++)if(E[q].log&&E[q].place!==pl&&firstOf[E[q].place]<i){j=q;break;}
    if(j<0||E[j].cls===e.cls)return;var nx=E[j],r=rem[pl];if(r!==undefined&&r<=nx.start)return;
    var cx=x(e.cls),y=y0+j*dy,w=Math.min(bw,lw);
    var lines=['○ line '+e.line+' still set:','no hits from here'].concat(r!==undefined?['until removed at '+clk(r)]:[]);
    sv+='<g class="nohit"><rect x="'+(cx-w/2)+'" y="'+(y-12)+'" width="'+w+'" height="'+(lines.length*12+8)+'" rx="5"/>'
      +lines.map(function(t,j){return '<text x="'+(cx-w/2+6)+'" y="'+(y+j*12)+'">'+esc(t)+'</text>';}).join('')+'</g>';RV.kinds.nh=1;});
  if(tail){var le=E[E.length-1],lx=x(le.cls),ly=y0+(E.length-1)*dy+bh;sv+='<path class="tail" d="M'+lx+' '+ly+'V'+(ly+28)+'"/><text class="tl" x="'+(lx+8)+'" y="'+(ly+22)+'">running…</text>';}
  var leg='',names={entry:['#e11d48',E[0].log?'first hit':'first pause'],ret:['#7c3aed','back in the caller'],call:['#0891b2','a call'],step:['#16a34a','same method'],next:['#94a3b8','next pause']};
  leg+='<span class="rsl bpz">PAUSED</span><span>the program stopped here</span><span class="rsl bl">LOGGED</span><span>a logpoint printed, the program ran on (dashed box; &#215;N = its hits, in a row or taking turns)</span>';
  Object.keys(kinds).forEach(function(k){if(names[k])leg+='<span style="color:'+names[k][0]+'"><i></i>'+names[k][1]+'</span>';});
  if(kinds.gap)leg+='<span style="color:var(--muted)">+0.4 s = time since the box before</span>';
  if(kinds.loop)leg+='<span style="color:var(--muted)">alternating &#215;N = the boxes took turns N times (a loop)</span>';
  if(Object.keys(diff).length)leg+='<span class="rsl dif">bold red</span><span>what differs between the hits of a logpoint</span>';
  if(st.fin&&P.some(function(p){return isRoot(st,p);}))leg+='<span style="color:#dc2626">&#9632; root cause (the agent&#39;s conclusion)</span>';
  if(RV.kinds.chk)leg+='<span class="rsl chk">&#10003; checked by the '+esc(agT())+'</span>';
  if(RV.kinds['var'])leg+='<span class="rsl var">variables when it paused</span>';
  return '<div class="map">'+sv+RV.join('')+'</svg><div class="leg">'+leg+'</div></div>';
}
function mapPauses(st){
  var P=st.pauses,W=440,RV=[];RV.kinds={};
  if(!P.length){var live=st.program==='running'&&!st.fin;
    return '<div class="map"><svg viewBox="0 0 '+W+' 70"><g class="waitg"><rect x="20" y="10" width="'+(W-40)+'" height="48" rx="10"/><text x="'+W/2+'" y="39" text-anchor="middle">'+(live?'&#8987; Waiting for the first pause':'No pause yet')+'</text></g></svg></div>';}
  var L=lanesOf(P),n=L.length,lw=Math.min(190,(W-20)/n-12),y0=50,dy=isIJ()?112:86,bw=132,bh=34;
  var x=function(c){return 10+(L.indexOf(c)+.5)*((W-20)/n);};
  var tail=st.program==='running'&&!st.fin, H=y0+P.length*dy+(tail?16:0)+(st.fin?6:0);
  var sv='<svg viewBox="0 0 '+W+' '+H+'" style="--svgw:'+W+'px">',kinds={};
  L.forEach(function(c,k){var cx=x(c),cur=st.program==='paused'&&!st.fin&&P[P.length-1].cls===c;
    sv+='<g class="lane'+(cur?' cur':'')+'" style="'+colour(k)+'"><rect x="'+(cx-lw/2)+'" y="4" width="'+lw+'" height="26" rx="7"/><text x="'+cx+'" y="22" text-anchor="middle"'+(c.length*7.4>lw-10?' textLength="'+(lw-12)+'" lengthAdjust="spacingAndGlyphs"':'')+'>'+esc(c)+'</text></g><path class="guide" d="M'+cx+' 30V'+H+'"/>';});
  P.forEach(function(p,i){var cx=x(p.cls),y=y0+i*dy,k;
    if(i===0){k=['entry','first pause'];sv+='<g class="e-entry"><path class="ln" d="M'+cx+' 32V'+(y-2)+'"/><text class="lb" x="'+(cx+6)+'" y="'+(y-6)+'">first pause</text></g>';}
    else{var a=P[i-1],ax=x(a.cls),ay=y0+(i-1)*dy;k=moveKind(a,p);var mid=ay+bh+26;
      var sy=ay+bh+(isRoot(st,a)?20:0);var d=ax===cx?'M'+cx+' '+sy+'V'+(y-2):'M'+ax+' '+sy+'V'+mid+'H'+cx+'V'+(y-2);
      var right=cx<W/2||ax>cx;var tx=ax===cx?cx+6:(right?cx+6:cx-6),anchor=(ax===cx||right)?'start':'end';
      sv+='<g class="e-'+k[0]+'"><path class="ln" d="'+d+'"/><text class="lb" x="'+tx+'" y="'+(mid+14)+'" text-anchor="'+anchor+'">'+esc(k[1])+'</text></g>';}
    kinds[k[0]]=k[1].replace(/ [A-Z]\w*\.\w+$/,' the caller');
    var cur=st.program==='paused'&&i===P.length-1&&!st.fin,root=isRoot(st,p);
    sv+='<g class="box'+(cur?' cur':'')+(root?' root':'')+(openId==='p'+i?' sel':'')+'" style="'+laneColour(st,p.cls)+'" data-o="p'+i+'" onclick="openD(\'p'+i+'\')"><rect x="'+(cx-bw/2)+'" y="'+y+'" width="'+bw+'" height="'+bh+'" rx="6"/>'
      +'<text class="n" x="'+(cx-bw/2+7)+'" y="'+(y+13)+'">'+(i<9?'0':'')+(i+1)+'</text><text class="l" x="'+(cx+bw/2-7)+'" y="'+(y+13)+'" text-anchor="end">line '+p.line+'</text>'
      +'<text class="m" x="'+(cx-bw/2+7)+'" y="'+(y+28)+'">'+esc(p.method)+'()</text></g>';
    rsValSvg(st,p,cx,y+bh+(isRoot(st,p)?22:0),W,RV,n===1);
    if(root){var pt='ROOT CAUSE'+(rootLine()&&rootLine()!==String(p.line)?' \u00b7 LINE '+rootLine():' \u00b7 AGENT'),pw=Math.max(bw,pt.length*6.6+16);
      sv+='<g class="pill"><rect x="'+(cx-pw/2)+'" y="'+(y+bh+4)+'" width="'+pw+'" height="15" rx="7"/><text x="'+cx+'" y="'+(y+bh+15)+'" text-anchor="middle">'+esc(pt)+'</text></g>';}});
  if(tail){var l=P[P.length-1],lx=x(l.cls),ly=y0+(P.length-1)*dy+bh;sv+='<path class="tail" d="M'+lx+' '+ly+'V'+(ly+28)+'"/><text class="tl" x="'+(lx+8)+'" y="'+(ly+22)+'">running…</text>';}
  var leg='',names={entry:['#e11d48','first pause'],ret:['#7c3aed','back in the caller'],call:['#0891b2','a call'],step:['#16a34a','same method'],next:['#94a3b8','next pause']};
  Object.keys(kinds).forEach(function(k){leg+='<span style="color:'+names[k][0]+'"><i></i>'+names[k][1]+'</span>';});
  if(st.fin&&P.some(function(p){return isRoot(st,p);}))leg+='<span style="color:#dc2626">&#9632; root cause (the agent&#39;s conclusion)</span>';
  if(RV.kinds.chk)leg+='<span class="rsl chk">&#10003; checked by the '+esc(agT())+'</span>';   // only the kinds drawn
  if(RV.kinds['var'])leg+='<span class="rsl var">variables when it paused</span>';
  return '<div class="map">'+sv+RV.join('')+'</svg><div class="leg">'+leg+'</div></div>';
}
function inspections(st,p){ // expands done while paused at p
  var i=D.steps.indexOf(p),out='';
  for(var k=i+1;k<D.steps.length;k++){var s=D.steps[k];if(s.kind!=='INSPECT')break;if(!st.done(s)||!s.fields)continue;
    var f=s.fields,all=f.length,keep=f.filter(function(r){return /^[a-z]/.test(r[0])&&['backtrace','depth','suppressedExceptions','stackTrace'].indexOf(r[0])<0;});
    out+='<h3>'+esc(s.args.path)+' <span class="tag obs">OBSERVED</span></h3><table class="v"><tr><th>Field</th><th>Type</th><th>Value</th></tr>'
      +keep.map(function(r){return '<tr><td>'+esc(r[0])+'</td><td>'+esc(r[1])+'</td><td>'+esc(r[2])+'</td></tr>';}).join('')
      +'</table><div class="hidden">'+(all-keep.length)+' of '+all+' fields hidden: static constants and JVM internals.</div>';}
  // exception chain, from the messages read
  var msgs=[];for(var k2=i+1;k2<D.steps.length;k2++){var s2=D.steps[k2];if(s2.kind!=='INSPECT')break;if(!st.done(s2)||!s2.fields)continue;
    var m=s2.fields.filter(function(r){return r[0]==='detailMessage';})[0];if(m)msgs.push([s2.args.path,m[2]]);}
  var chain=msgs.length?'<h3>Exception <span class="tag obs">OBSERVED</span></h3><div class="chain">'+msgs.map(function(m,j){return (j?'<div class="c">&#8627; caused by</div>':'')+'<code>'+esc(m[0])+'</code>: '+esc(m[1]);}).join('')+'</div>':'';
  return chain+(out?'<details class="more"><summary>Fields read</summary>'+out+'</details>':'');
}
function callsAt(st,from,to){var r=[];for(var k=from;k<to&&k<D.steps.length;k++){var s=D.steps[k];if(s.start<=st.T)r.push(s);}return r;}
function callList(st,list){return '<details class="calls" data-k="c'+list[0].n+'"><summary>'+list.length+' tool call'+(list.length>1?'s':'')+'</summary>'+list.map(function(s){
  return '<div style="margin-top:6px"><span class="st '+stCls(st,s)+'">'+stTxt(st,s)+'</span> <b>'+s.n+'. '+esc(s.title)+'</b> <span class="hidden">'+esc(s.tool)+(st.done(s)?' · '+dur(s.ms):'')+'</span>'
   +(st.done(s)&&s.reader.length?'<pre>'+esc(s.reader.join('\n'))+'</pre>':'')+'</div>';}).join('')+'</details>';}
// An open step of IntelliJ's launch pipeline runs alongside others (launch and its build): RUNNING, not NO RESULT.
function stTxt(st,s){var mg=msgOf(s);if(mg)return mg.claude?'AGENT':'YOU';return st.done(s)?(s.status==='FAILED'?'FAILED':s.status==='INFO'?'INFO':'OK'):(st.fin||(st.cur!==s&&!actKind(s))?'NO RESULT':'RUNNING');}
function stCls(st,s){var mg=msgOf(s);if(mg)return mg.claude?'msgc':'msgy';return st.done(s)?(s.status==='FAILED'?'bad':s.status==='INFO'?'info':'ok'):(st.fin||(st.cur!==s&&!actKind(s))?'nr':'run');}
function card(st){
  var h='',S=D.steps,P=st.pauses,curKey='prep',det={},anchors=[],finCard='';
  var firstStop=S.indexOf(S.filter(function(x){return x.kind==='STOP';})[0]);if(firstStop<0)firstStop=S.length;   // no wait yet: everything so far is preparation
  var prep=S.filter(function(s,k){return (s.kind==='BREAKPOINT'||s.kind==='LAUNCH')&&s.start<=st.T&&k<firstStop;});
  if(prep.length){
    var busy=prep.some(function(s){return !st.done(s);}),nb=isIJ()?bpCount(prep):prep.filter(function(s){return s.kind==='BREAKPOINT';}).length,la=prep.filter(function(s){return s.kind==='LAUNCH'&&(!isIJ()||realLaunch(s));})[0],lf=isIJ()&&!la&&prep.some(function(s){return s.kind==='LAUNCH'&&s.status==='FAILED';});
    h+='<div class="blk'+(busy?' cur':'')+'" id="prep" style="--cc:#7c3aed" onclick="openD(\'prep\')"><span class="ic">&#9881;</span><span class="tt">Preparation <span class="ch">&#183; '+nb+' breakpoint'+(nb>1?'s':'')+(la?' &#183; '+(st.done(la)?'app started':'starting the app…'):lf?' &#183; launch failed':'')+'</span></span>'+GMARK('prep')+'<span class="at">'+clk(prep[0].start)+(la&&st.done(la)?' – '+clk(la.end):'')+'</span></div>'+GSLOT('prep');anchors.push({g:'prep',t:-1});
    // OPEN-85: each skipped generated class under the last of its breakpoints in this list
    var notes={};skipsSeen(st).forEach(function(k){var at=-1,n=0;prep.forEach(function(s,j){if(s.kind==='BREAKPOINT'&&k.lines.some(function(l){return bpKey(s.args)===k.base+':'+l;})){at=j;n++;}});
      if(at>=0)notes[at]=(notes[at]||'')+skipNote(k,n);});
    det.prep={t:'Preparation',h:'<ul class="list">'+prep.map(function(s,j){
      var t=s.kind==='LAUNCH'?'Started <span class="m">'+esc(D.title)+'</span> in debug mode':'Breakpoint <span class="m">'+esc(bpKey(s.args))+'</span>';
      return '<li>'+(st.done(s)?'&#10003; ':'<span class="spin"></span>')+t+(s.args.purpose?'<span class="p">'+esc(s.args.purpose)+' <span class="tag agent">AGENT</span></span>':'')+(notes[j]||'')+'</li>';}).join('')+'</ul>'+callList(st,prep)};
    if(busy)curKey='prep';}
  var stops=S.filter(function(s){return s.kind==='STOP';});
  stops.forEach(function(w,i){
    if(w.start>st.T)return;
    if(!st.done(w)){h+='<div class="conn live" id="w'+i+'"><span class="spin"></span><b>Program running</b> &#183; waiting for '+(i?'the next':'the first')+' pause &#183; '+dur(st.T-w.start)+'</div>';curKey='w'+i;return;}
    // A wait that ended without a pause (the agent's timeout ran out, or the program ended): one line, no block.
    // fix3b (Ayan, 6 Dec 12:11, option A): in IntelliJ the program's end is its own row ("IntelliJ: Program ended: ..."),
    // so no "Program ended" line here, which read as if everything had ended while the agent still worked
    if(!w.cls){if(!(w.ended&&isIJ()))h+='<div class="conn">'+(w.ended?'&#9632; <b>Program ended</b>':'Waited <b>'+dur(w.ms)+'</b> &#183; no breakpoint reached (the program was still running)')+'</div>';
      var k2=S.indexOf(w)+1;while(k2<S.length&&S[k2].kind==='INSPECT')k2++;var r2=S[k2];
      if(r2&&r2.kind==='STEP'&&r2.start<=st.T)h+='<div class="conn">'+(st.done(r2)?(r2.status==='FAILED'?'&#9888; <b>Resume refused</b>':'&#9654; <b>Resumed</b>'):'<span class="spin"></span><b>Resuming</b>')+(r2.args.purpose?' &#183; '+esc(r2.args.purpose)+' <span class="tag agent">AGENT</span>':'')+'</div>';
      return;}
    var p=w,pi=P.indexOf(p),isCur=st.program==='paused'&&pi===P.length-1&&!st.fin;
    var ranFrom=null;for(var q=S.indexOf(p)-1;q>=0;q--){var sq=S[q];if((sq.kind==='LAUNCH'||sq.kind==='STEP')&&sq.end!=null){ranFrom=sq.end;break;}if(sq.kind==='STOP'&&sq.cls)break;}
    var ran=ranFrom!=null?Math.max(0,p.end-ranFrom):p.ms;
    h+='<div class="conn">Program ran &#183; '+(i===0?'first':'next')+' pause reported <b>'+dur(ran)+'</b> after '+(ranFrom==null?'waiting began':i===0?'the launch':'resuming')+'</div>';
    var nx=S.indexOf(p)+1,end=nx;while(end<S.length&&S[end].kind==='INSPECT')end++;
    var ins=callsAt(st,nx,end),reading=ins.filter(function(s){return !st.done(s)&&st.cur===s;})[0],exc=ins.some(function(s){return st.done(s)&&s.fields&&s.fields.some(function(r){return r[0]==='detailMessage';});});
    var root=isRoot(st,p),pend=(isIJ()&&pauseEnd(st,S,p))||{at:p.end};
    h+='<div class="blk'+(isCur?' cur':'')+'" id="p'+pi+'" style="'+laneColour(st,p.cls)+'" onclick="openD(\'p'+pi+'\')"><span class="ic">&#10073;&#10073;</span><span class="tt">'+(pi+1)+'&nbsp;&#183;&nbsp;<span class="m">'+esc(p.cls+'.'+p.method+':'+p.line).replace(/\./g,'.<wbr>')+'</span>'
      +' <span class="ch">&#183; '+p.vars.length+' variables'+(exc?' &#183; exception':'')+(reading?' &#183; reading '+esc(reading.args.path||'')+'…':'')+'</span></span>'
      +(root?'<span class="here" style="--cc:#b91c1c" title="The agent&#39;s root cause: line '+esc(rootLine())+'">ROOT CAUSE'+(rootLine()&&rootLine()!==String(p.line)?' &#183; LINE '+esc(rootLine()):'')+'</span>':isCur?'<span class="ldot" style="--d:var(--cc)"></span><span class="here">PAUSED HERE</span>':'')+GMARK('p'+pi)+'<span class="at">'+clk(p.start)+' – '+clk(pend.at)+'</span></div>'+GSLOT('p'+pi);anchors.push({g:'p'+pi,t:p.end,own:p});
    var bpPurpose=st.bps[p.cls+':'+p.line]||'',f=st.fin&&an().findings?an().findings.filter(function(f){return f.at===p.cls+'.'+p.method+':'+p.line;})[0]:null;
    det['p'+pi]={t:'Pause '+(pi+1)+' &#183; <span style="font-family:var(--mono)">'+srcLink(p.cls,p.line,p.cls+'.'+p.method+':'+p.line,p.n)+'</span>',h:
      '<div class="sub">waited '+clk(p.start)+' – '+clk(p.end)+' &#183; called from '+esc(p.frames[1]||'')+' &#183; thread '+esc((p.thread||'').replace(/ \(index.*\)/,''))+'</div>'
      +(bpPurpose?'<h3>Why the agent paused here <span class="tag agent">AGENT</span></h3><div class="prose agenttext">'+il(bpPurpose)+'</div>':'')
      +(f?'<h3>What the agent found here <span class="tag agent">AGENT</span></h3><div class="prose agenttext">'+il(f.text)+'</div>':'')
      +'<h3>Variables <span class="tag obs">OBSERVED</span></h3><table class="v"><tr><th>Name</th><th>Type</th><th>Value</th></tr>'+p.vars.map(function(r){return '<tr><td>'+esc(r[0])+'</td><td>'+esc(r[1])+'</td><td>'+esc(r[2])+'</td></tr>';}).join('')+'</table>'
      +inspections(st,p)+callList(st,[p].concat(ins))};
    if(isCur)curKey='p'+pi;
    var r=S[end];if(r&&r.kind==='STEP'&&r.start<=st.T){h+='<div class="conn">'+(st.done(r)?(r.status==='FAILED'?'&#9888; <b>Resume refused</b>':'&#9654; <b>Resumed</b>'):'<span class="spin"></span><b>Resuming</b>')+(r.args.purpose?' &#183; '+esc(r.args.purpose)+' <span class="tag agent">AGENT</span>':'')+'</div>';
      if(i===stops.length-1&&st.done(r)&&!st.fin){h+='<div class="conn live" id="after"><span class="spin"></span><b>Program running</b> &#183; the agent has not asked to wait for another pause &#183; '+dur(st.T-r.end)+'</div>';curKey='after';}}
  });
  if(st.fin){curKey='fin';var a=an(),oc=D.outcome,fin=isIJ()?lrNote(st):'';
    anchors.push({g:'end',t:endAt(st,anchors)});h+='<div class="conn gend">&#9632; '+(oc&&oc!=='FINISHED'?(recStopped()?'Recording stopped':'Investigation ended'):isIJ()?'The agent finished its turn':'Program ended &#183; cleaned up')+GMARK('end')+'</div>'+GSLOT('end');
    var tv=a.trackedValue,seenAt=[],fvH=isIJ()&&D.conclusion?fixVerify(D.conclusion,st):null;
    if(tv&&tv.name){var key=String(tv.name).split('.').pop();st.pauses.forEach(function(p,pi){(p.vars||[]).forEach(function(v){if(v[0]===tv.name||v[0]===key)seenAt.push([pi,v[0],v[2]]);});});}
    if(oc&&oc!=='FINISHED')fin+='<div class="prose" style="font-weight:600">'+(oc==='STOPPED'?'Stopped in Eclipse':'Ended without the agent finishing it')+'</div>';
    if(a.title)fin+='<div class="prose" style="font-weight:600">'+esc(a.title)+'</div>';
    if(tv&&tv.name){var wrongSeen=seenAt.filter(function(x){return tv.actual!=null&&String(x[2])===String(tv.actual);});
      fin+='<h3>Value followed</h3><div class="vf"><span class="k">value</span><span style="font-family:var(--mono)">'+esc(tv.name)+'</span>'
       +(tv.expected!=null?'<span class="k">expected</span><span>'+esc(tv.expected)+'</span>':'')
       +'<span class="k">recorded</span><span>'+(seenAt.length?seenAt.map(function(x){return esc(x[1]+' = '+x[2])+' at pause '+(x[0]+1);}).join('; ')+' <span class="tag obs">OBSERVED</span>':'not read at any pause')+'</span>'
       +(tv.actual!=null?'<span class="k">wrong value</span><span>'+esc(tv.actual)+' &#8212; '+(wrongSeen.length?'seen at pause '+(wrongSeen[0][0]+1)+' <span class="tag obs">OBSERVED</span>':'not seen at any pause; this is the agent&#39;s reading')+'</span>':'')+'</div>';}
    var rc=a.rootCause;if(rc&&(rc.explanation||rc.file))fin+='<h3>Root cause <span class="tag agent">AGENT</span></h3><div class="prose">'+il(rc.explanation||'')+'</div>';
    var src=a.source;if(!fvH&&src&&src.lines&&src.lines.length)fin+='<div class="sub" style="margin-top:4px">'+esc(String(src.path||'').split('/').pop())+' <span class="tag obs">SOURCE READ BY THE TOOL</span></div><div class="src">'+(function(){var L=src.lines.map(function(l){return String(l).replace(/\t/g,'    ');}),ind=L.filter(function(l){return l.trim();}).reduce(function(m,l){return Math.min(m,l.match(/^ */)[0].length);},99);
      return L.map(function(l,j){var n=(src.from||1)+j;return '<div class="'+(n>=src.highlightFrom&&n<=src.highlightTo?'hl':'')+'"><span class="ln">'+n+'</span>'+esc(l.slice(Math.min(ind,l.match(/^ */)[0].length)))+'</div>';}).join('');})()+'</div>';
    else if(a.sourceNote)fin+='<div class="sub">'+esc(a.sourceNote)+'</div>';
    if(a.fix)fin+='<h3>Suggested fix (not applied)</h3><div class="prose">'+il(a.fix)+'</div>';
    if(a.notObserved&&a.notObserved.length)fin+='<h3>Not observed</h3><div class="prose">'+il([].concat(a.notObserved).join(' '))+'</div>';
    if(D.cleanup.length)fin+='<h3>Cleanup</h3><ul class="list">'+D.cleanup.filter(function(c){return !/^Action:/.test(c);}).map(function(c){return '<li>&#10003; '+esc(c)+'</li>';}).join('')+'</ul>';
    if(fvH)fin+=fvH+'<details class="more" data-k="md"><summary>The agent\'s full answer</summary><div class="md">'+md(D.conclusion)+'</div></details>';
    else if(D.conclusion)fin+=(a.title?'<details class="more" data-k="md"><summary>The agent\'s full write-up</summary><div class="md">'+md(D.conclusion)+'</div></details>':'<div class="md">'+md(D.conclusion)+'</div>')+(isIJ()?edBlock(st):'');
    if(M&&M.live&&M.hasReport)fin+='<div style="margin-top:8px"><button class="xbtn" onclick="return adCall(\'openReport\')">Open report</button></div>';
    var ttl=oc==='STOPPED'?'Stopped':oc&&oc!=='FINISHED'?'Ended':'Conclusion';
    det.fin={t:ttl+(a.title||D.conclusion?' <span class="tag agent">AGENT</span>':''),h:fin};
    finCard='<div class="card fin'+(finOpen?'':' shut')+'" id="fin"><h2 class="fh" onclick="finOpen=!finOpen;draw(window.__T);return false;" title="Click to '+(finOpen?'fold':'open')+'"><span class="fold">&#9662;</span>&#10003; '+ttl+(a.title||D.conclusion?' <span class="tag agent">AGENT</span>':'')+'<span class="at">'+clk(D.finish)+'</span></h2>'+(finOpen?fin:'<div class="sub">'+esc(a.title||'')+'</div>')+'</div>';
    h+='<div class="conn"><a href="#" class="tofin" onclick="if(avOn)return avSet(null,\'cc\');var f=document.getElementById(\'fin\');if(f)f.scrollIntoView({block:\'start\',behavior:\'smooth\'});return false;">&#8599; Go to the Conclusion</a></div>';}
  // Agent Debug Recorder for IntelliJ (Ayan, 2 Dec 13:10; report/ORIGIN.md): the investigation stays open after the agent
  // answers (AGENT ANSWERED), so the live view showed no Conclusion while the report written at that answer did. Now
  // the live view shows the agent's latest answer as the Conclusion too, saying the investigation is still open.
  else if(isIJ()){var ans=null;st.seen.forEach(function(s){var m=msgOf(s);if(m&&m.claude&&/answer/.test(m.kind)&&st.done(s))ans=s;});
    if(ans){var atxt=(ans.reader||[]).join('\n'),   // the whole answer (its lines are reader lines since v0.3-36)
      fvL=fixVerify(atxt,st),
      afin='<div class="sub">Answer of the '+agT()+' at '+clk(ans.start)+'. The investigation is still open: a reply to the '+agT()+' in the same conversation continues it.</div>'+lrNote(st)
        +(fvL?fvL+'<details class="more" data-k="md"><summary>The agent\'s full answer</summary><div class="md">'+md(atxt)+'</div></details>':'<div class="md">'+md(atxt)+'</div>'+edBlock(st));
      det.fin={t:'Conclusion <span class="tag agent">AGENT</span>',h:afin};
      finCard='<div class="card fin'+(finOpen?'':' shut')+'" id="fin"><h2 class="fh" onclick="finOpen=!finOpen;draw(window.__T);return false;" title="Click to '+(finOpen?'fold':'open')+'"><span class="fold">&#9662;</span>&#10003; Conclusion <span class="tag agent">AGENT</span><span class="at">'+clk(ans.start)+'</span></h2>'+(finOpen?afin:'<div class="sub">'+esc(atxt.split('\n')[0])+'</div>')+'</div>';}}
  // REC-224: in IntelliJ recordings a step's details are made only when its popup is drawn (a getter), not for every
  // step at every redraw; which steps are in the Call Log is worked out then too, once per drawing
  var rsi=null,rsiOf=function(){if(!rsi){rsi={};rows(st).forEach(function(r){rsi[r.si]=1;});}return rsi;};
  st.seen.forEach(function(s){if(isIJ()){Object.defineProperty(det,'s'+s.n,{enumerable:true,configurable:true,get:function(){return tlDet(st,s,rsiOf());}});return;}det['s'+s.n]={t:'Step '+s.n+' &#183; '+esc(s.title),h:'<div class="sub">'+esc(s.tool||'')+' &#183; '+clk(s.start)+(st.done(s)?' – '+clk(s.end)+' &#183; '+dur(s.ms):' &#183; no result')+'</div>'+(s.args.purpose?'<h3>Why <span class="tag agent">AGENT</span></h3><div class="prose agenttext">'+esc(s.args.purpose)+'</div>':'')+(st.done(s)&&s.reader.length?'<h3>Result <span class="tag obs">OBSERVED</span></h3><pre>'+esc(s.reader.join('\n'))+'</pre>':'')};});
  return {h:h,key:curKey,det:det,anchors:anchors,fin:finCard};
}
function calls(st){var L=st.seen;if(!L.length)return '';
  var cur=RPL.on&&RPL.i>=0?(rplRows()[RPL.i]||{}).si:-2;
  // 30 Nov (Ayan 19:20, mockup all-tool-calls-latest-row): live only, the running call glows ("live"); with nothing
  // running the newest row stays highlighted ("last"). Finished, a report and a replay: no such highlight.
  var live=!!(M&&M.live)&&!st.fin&&!RPL.on;
  return '<table class="c">'+L.map(function(s,k){return callRow(st,s,k,L,cur,live);}).join('')+'</table>';}
// Requests in the Timeline (Ayan, 6 Dec 00:14, mockup timeline-requests-ShopFlowApplication-v8): a command that sends
// requests says "sent" with the method, the full URL and its recorded result; the read of a background request's output
// says whose answer it is. Read from the recorded command only; headers never shown. IntelliJ recordings only.
function tlChip(out,first){var t=/^HTTP \d{3}$/.test(out)?out+(first?' \u00b7 '+first:''):first||out;if(t.length>60)t=t.slice(0,60)+'\u2026';
  var bad=/^(HTTP [45]\d\d|failed|no response)/.test(out);return ' <span class="rqr'+(bad?' bad':'')+'">'+esc(t)+'</span>';}
function tlReqLine(x){return '<span class="fvm fvm'+esc(x.method)+'">'+esc(x.method)+'</span> <code class="rq">'+esc(x.url)+'</code>';}
function tlReq(st,s,ak){if(!isIJ())return null;
  if(ak==='cmd'){var cmd=fvArg(s,'command');if(!cmd||!FV_REQ.test(cmd))return null;var it=fvCmdItem(st,s,cmd);if(!it.reqs.length)return null;
    var more=it.reqs.length-1;
    return AgT()+' sent '+tlReqLine(it.reqs[0])+(it.loop?' <span class="rqn">repeated in a loop</span>':'')+(more?' <span class="rqn">and '+more+' more request'+(more>1?'s':'')+'</span>':'')
      +(it.bg?' <span class="rqn">in the background</span>':'')+(it.out==='running'?'':tlChip(it.out,it.first))+(it.bgn?' <span class="rqn">answer read at</span> '+fvStepLink(it.bgn):'');}
  if(ak==='rd'){var m=fvArg(s,'file_path').match(/tasks[\\\/]([\w-]+)\.output\s*$/);if(!m)return null;
    var src=st.seen.filter(function(x){return x!==s&&isShell(x)&&fvArg(x,'backgroundTaskId').trim()===m[1];})[0];if(!src)return null;
    var c=fvArg(src,'command'),q=fvReqs(c);if(!q.reqs.length)return null;var it2=fvCmdItem(st,src,c);if(it2.bgn!==s.n)return null;
    return AgT()+' read the answer to '+tlReqLine(q.reqs[0])+' '+fvStepLink(src.n)+tlChip(it2.out,it2.first);}
  return null;}
// Values checked at a pause (REC-125, Ayan 6 Dec 02:14, mockup timeline-checked-at-pause-ShopFlowApplication-v8): the
// expressions the agent evaluated while the program was paused, under that pause, the code on the left (package names
// dropped) and the value as recorded on the right. One text the agent built from parts ("a + \" | tx=\" + b") is split
// back into its parts when every label is found in the value, in order; otherwise it is shown whole. Those Evaluate rows
// fold into their pause. IntelliJ recordings only.
function tlShort(code){return String(code).replace(/\b(?:[a-z_][\w]*\.)+(?=[A-Z])/g,'');}
function tlOperands(ex){var out=[],cur='',d=0,q=null,i,c;
  for(i=0;i<ex.length;i++){c=ex[i];
    if(q){cur+=c;if(c==='\\'&&i+1<ex.length){cur+=ex[++i];}else if(c===q)q=null;continue;}
    if(c==='"'||c==="'"){q=c;cur+=c;continue;}
    if(c==='('||c==='['||c==='{')d++;else if(c===')'||c===']'||c==='}')d--;
    if(c==='+'&&d===0){out.push(cur.trim());cur='';continue;}
    cur+=c;}
  out.push(cur.trim());return out;}
function tlParts(ex,val){var v=val;try{if(/^".*"$/.test(val))v=JSON.parse(val);}catch(z){}
  var ops=tlOperands(ex),lit=function(o){return /^"(?:\\.|[^"\\])*"$/.test(o);},whole=[{code:tlShort(ex),label:'',value:v}];
  if(ops.length<3||!ops.some(lit)||ops.filter(function(o){return !lit(o);}).length<2)return whole;
  var pairs=[],pos=0,pend=null,label='';
  for(var i=0;i<ops.length;i++){var o=ops[i];
    if(lit(o)){var t;try{t=JSON.parse(o);}catch(z){return whole;}var at=v.indexOf(t,pos);if(at<0||(pend===null&&at!==pos&&pairs.length))return whole;
      if(pend!==null){pairs.push({code:pend.code,label:pend.label,value:v.slice(pos,at)});pend=null;}
      pos=at+t.length;label=t.replace(/^[\s|,;:]+/,'').replace(/[\s|,;:=]+$/,'');if(!/[A-Za-z0-9]/.test(label))label='';}   // REC-197: a separator such as " / " is no label
    else{if(pend!==null)return whole;pend={code:tlShort(o),label:label};label='';}}
  if(pend!==null)pairs.push({code:pend.code,label:pend.label,value:v.slice(pos)});
  return pairs.length?pairs:whole;}
// The result reads "<expression> = <value>", with the whole expression even when the argument was cut short: the first
// " = " outside quotes and brackets ends the expression, which must start with the recorded argument.
function tlEval(x){var ex=fvArg(x,'expression');if(!ex)return null;ex=ex.trim().replace(FV_CUT,'');
  var r=(x.reader||[]),k=r.findIndex(function(l){return /^Result:/.test(l);});if(k<0)return null;
  var res=r.slice(k).join('\n').replace(/^Result:\s*/,''),d=0,q=null,i,c;
  for(i=0;i<res.length;i++){c=res[i];
    if(q){if(c==='\\')i++;else if(c===q)q=null;continue;}
    if(c==='"'||c==="'"){q=c;continue;}
    if(c==='('||c==='['||c==='{')d++;else if(c===')'||c===']'||c==='}')d--;
    else if(d===0&&res.substr(i,3)===' = '){var full=res.slice(0,i);if(full.indexOf(ex)!==0)return null;return tlParts(full,res.slice(i+3).trim());}}
  return null;}
// REC-144 (R3, lesson 14 Selenium run, 6 Dec 22:05): a pause lasts until the program is resumed or stepped, the agent
// (Claude) stops the session, or the program ends; not only the instant IntelliJ reported it ("1:21 – 1:21", 0 ms while
// the agent read values until 1:44 and stopped at 1:48). Still paused: up to now.
function pauseEnd(st,L,p){var i=L.indexOf(p);if(i<0)return null;
  for(var j=i+1;j<L.length;j++){var s=L[j];if(s.start==null||s.start>st.T)break;
    if(s.kind==='STEP')return {at:s.start,how:'resumed'};
    if(s.tool==='xdebug_control_session'&&/^\s*STOP\s*$/i.test(fvArg(s,'action')))return {at:s.start,how:'stopped by the agent (Claude)'};
    if(s.kind==='STOP'&&!/^Paused/.test(s.title||''))return {at:s.start,how:'the program ended'};
    if(s.kind==='STOP'||s.kind==='LAUNCH')return {at:s.start,how:''};}
  return st.fin?null:{at:st.T,how:'still paused'};}
// REC-196 (Ayan, 9 Dec 02:12-02:17, mockup pause-also-read-here, frame values open): the agent's other reads between a
// pause and its resume (call stack, another frame's variables, status, a refused evaluation) join the pause's box as
// "Also read here", in order, each with its time and step; they leave the list like evaluations do.
var TL_READS=/^(xdebug_get_stack|xdebug_get_stack_trace|xdebug_get_frame_values|xdebug_get_variables|xdebug_get_debugger_status)$/;
function tlChecks(st){if(st.__chk)return st.__chk;var by={},fold={},rd={},L=st.seen;
  if(isIJ())L.forEach(function(s,i){if(!(s.kind==='STOP'&&/^Paused/.test(s.title)))return;
    for(var j=i+1;j<L.length;j++){var x=L[j];if(x.kind==='STOP'||x.kind==='STEP'||x.kind==='LAUNCH')break;
      if(x.tool==='xdebug_evaluate_expression'&&st.done(x)&&x.status==='OK'){var e=tlEval(x);if(e){e.forEach(function(q){q.at=x.start;});(by[s.n]=by[s.n]||[]).push(e);fold[x.n]=true;continue;}}
      if(st.done(x)&&(TL_READS.test(x.tool||'')||(x.tool==='xdebug_evaluate_expression'&&x.status!=='OK'))){(rd[s.n]=rd[s.n]||[]).push(x);fold[x.n]=true;}}});
  return st.__chk={by:by,fold:fold,rd:rd};}
function tlChecksBox(list,from,pe){var all=[].concat.apply([],list),n=all.length;
  return '<div class="tlchk"><div class="tlchh">Checked while paused here <span class="tag obs">OBSERVED</span>'
    +(pe&&from!=null?' <span class="tlchw">&#183; paused '+clk(from)+' – '+clk(pe.at)+(pe.how?', '+esc(pe.how):'')+'</span>':'')+'</div>'
    // REC-193 (Ayan, 9 Dec 01:11-01:15: "we show the value but value of what?"): each result right after its expression,
    // under a header that says so; the type in words instead of IntelliJ's {Type@id}
    +'<div class="r12h">Expression &#8594; result</div><table>'
    +all.map(function(p){var r=tlValue(String(p.value));return '<tr><td class="cx r12">'+(p.at!=null?'<span class="cat">'+clk(p.at)+' &#183;</span> ':'')+'<span class="r12x">'+esc(p.code)+'</span>'
      +(p.label&&p.label!==p.code?' <span class="cl">'+esc(p.label)+'</span>':'')+' <span class="r12a">&#8594;</span> <b class="cv r12v">'+esc(r.v)+'</b>'+(r.t?' <span class="r12t">('+esc(r.t)+')</span>':'')+'</td></tr>';}).join('')+'</table></div>';}
// IntelliJ shows an object's value with its type and id, "2999.00" {BigDecimal@17476}: the value, and the type in words
// (quotes kept only for a String)
function tlValue(v){var m=/^"(.*)" \{([\w.$]+)@\d+\}$/.exec(v)||/^(.*?) \{([\w.$]+)@\d+\}$/.exec(v);
  if(!m)return {v:v,t:''};var type=m[2].split('.').pop();return {v:type==='String'?'"'+m[1]+'"':m[1],t:type==='String'?'':type};}
// REC-195 (Ayan, 9 Dec 02:03-02:05, "one pause shows value others do not why?"): the variables IntelliJ's debugger
// reported when the program paused, without "this"; the recorder's table keeps the session's line after the last value
function tlVars(s){return (s.vars||[]).filter(function(r){return r[0]!=='this';}).map(function(r){return [r[0],String(r[2]).replace(/\s*Session: .*$/,''),r[1]];});}
function tlVarsHtml(vs){return vs.map(function(r){return '<div class="tlvr"><span class="tlvn">'+esc(r[0])+'</span> <span class="r12a">=</span> <span class="tlvv">'+esc(r[1])+'</span>'+(r[2]?' <span class="tlvy">('+esc(r[2])+')</span>':'')+'</div>';}).join('');}
// REC-196: one line per other read; the values of another frame are shown open (Ayan, 9 Dec 02:17)
function tlReadHtml(x){var r=x.reader||[],res=r.join('\n'),t=x.tool,at='<span class="cat">'+clk(x.start)+' &#183;</span> ',link=' <span class="rdn">'+fvStepLink(x.n)+'</span>';
  var err=r.filter(function(l){return /^Error: /.test(l);})[0];
  if(x.status!=='OK'||err)return '<div class="tlvr">'+at+esc(x.title.replace(/^Evaluate /,'Evaluate: '))+' <span class="r12a">&#8594;</span> <span class="rdbad">refused'+(err?': '+esc(err.slice(7,127)):'')+'</span>'+link+'</div>';
  if(/stack/.test(t)){var n=(res.match(/totalFrames: (\d+)/)||[])[1],top=(res.match(/"presentation":"([^"]+)"/)||[])[1]||'';
    return '<div class="tlvr">'+at+'Call stack'+(n?' <span class="r12a">&#8594;</span> <b>'+n+' frame'+(n==='1'?'':'s')+'</b>':'')+(top?', top: <span class="tlvv">'+esc(top.replace(/ \(.*\)$/,''))+'</span>':'')+link+'</div>';}
  if(/frame_values|get_variables/.test(t)){var fi=(res.match(/frameIndex: (\d+)/)||[])[1],vals=[];
    r.forEach(function(l){var m=String(l).replace(/^Result:\s*/,'').match(/^[\s\u2502]*[\u251c\u2514]\u2500\s*\+?\s*(.+?) = (.*)$/);
      if(m){var v=m[2].replace(/\s*\{[\w.$\[\]]+@\d+\}\s*$/,'');vals.push([m[1],v||'('+(((m[2].match(/\{([\w.$]+)@/)||[])[1]||'object').split('.').pop())+')','']);}});
    return '<details class="tlvr rdd" open><summary>'+at+'Variables of frame '+esc(fi||'0')+' <span class="r12a">&#8594;</span> <b>'+vals.length+' value'+(vals.length===1?'':'s')+'</b>'+link+'</summary><div class="rdv">'+tlVarsHtml(vals)+'</div></details>';}
  return '<div class="tlvr">'+at+esc(x.title)+link+'</div>';}
// REC-201 (Ayan, 9 Dec 03:16): a logpoint's output that came back in a debugger call's result, whole and in order,
// under that call: the evidence the agent cites ("nine PRICE COMPUTED lines") can be counted in the report
// REC-209: the hits IntelliJ reported to the recorder while this call ran ("Logpoint hits seen in IntelliJ IDEA (18):")
// come first; a call's own result with the same output (the agent reading it) is shown only when there are none.
function tlLogOut(s){var r=s.reader||[],i=-1,n=0;
  r.some(function(l,k){var m=/^Logpoint hits seen in IntelliJ IDEA \((\d+)\):$/.exec(l);if(m){i=k;n=+m[1];return true;}return false;});
  if(i<0)r.some(function(l,k){var m=/^  logpoint output \((\d+)\):$/.exec(l);if(m){i=k;n=+m[1];return true;}return false;});
  if(i<0)return null;var out=[];for(var k=i+1;k<r.length&&/^    /.test(r[k]);k++)out.push(r[k].slice(4));return {n:n,lines:out};}
// More than 10 lines: the first 8, the rest behind "show N more" (REC-209: a logpoint in a loop prints up to 200 a place)
// 0.5.9 (Ayan, 20 Dec 2026 01:43): the place a logpoint line was printed at (File.java:line) opens the code in the live
// view, like a breakpoint's place in its row; the saved report keeps it as text.
function tlLogPlace(p,n){var m=/^(\S+\.(?:java|kt)):(\d+)$/.exec(p);if(!m||!(isIJ()&&M&&M.live))return esc(p);
  return '<a href="#" class="srcl" title="Open in the editor" onclick="return tlOpen(event,\''+esc(m[1].split('/').pop()).replace(/'/g,'')+'\',\''+m[2]+'\','+(n||0)+')">'+esc(p)+'</a>';}
function tlLogOutBox(lo,n){var row=function(l){var m=/^(\S+:\d+) \u00b7 (.*)$/.exec(l);return '<div class="tlvr">'+(m?'<span class="tlvy">'+tlLogPlace(m[1],n)+' &#183;</span> <span class="tlvv">'+esc(m[2])+'</span>':'<span class="tlvv">'+esc(l)+'</span>')+'</div>';};
  var head='<div class="tlv tllo"><div class="tlvh">Logpoint output &#183; '+lo.n+' line'+(lo.n===1?'':'s')+' <span class="tag obs">OBSERVED</span></div>';
  if(lo.lines.length>10)return head+lo.lines.slice(0,8).map(row).join('')+'<details class="lpmore"><summary>show '+(lo.lines.length-8)+' more</summary>'+lo.lines.slice(8).map(row).join('')+'</details></div>';
  return head+lo.lines.map(row).join('')+'</div>';}
function tlReadsBox(list,checked){return '<div class="tlchk tlrd"><div class="tlchh">'+(checked?'Also read here':'Read while paused here')+' <span class="tag obs">OBSERVED</span></div>'+list.map(tlReadHtml).join('')+'</div>';}
// Timeline rows with a code place open it in the editor (REC-126, Ayan 6 Dec 02:03-02:06): breakpoints and logpoints
// by File.java:line, pauses by class and line. Live view only; the saved report keeps the text.
function tlOpen(e,f,n,at){return at?lnOpen(e,'openSource',f,+n,at):(e&&(e.preventDefault(),e.stopPropagation()),adCall('openSource',f,n));}
function tlTitle(s,ak){var t=esc(dtitle(s));if(!(isIJ()&&M&&M.live))return t;
  if(ak==='ps'&&s.cls&&s.line){var lab=s.cls+'.'+s.method+':'+s.line,i=t.indexOf(esc(lab));
    return i<0?t:t.slice(0,i)+srcLink(s.cls,s.line,lab,s.n)+t.slice(i+esc(lab).length);}
  if(ak==='bp'||ak==='lp'||ak==='bpx')return t.replace(FV_REF,function(m,pre,f,n){var b=f.split('/').pop();
    return pre+'<a href="#" class="srcl" title="'+esc(lnTip(b,n,s.n,'Open in the editor'))+'" onclick="return tlOpen(event,\''+esc(b).replace(/'/g,'')+'\',\''+n+'\','+s.n+')">'+esc(f)+':'+n+'</a>';});
  return t;}
// REC-207 (Ayan, 9 Dec 20:46-20:56, mockup left-running.html): shell commands the agent started in the background and
// left running at its latest answer (a server holding its port), from that answer's LeftRunning field. Each has its
// command, the agent's description, the port it names, its start and the step that started it (same background task
// ID). Empty when the latest answer has none. Worked out once per drawing (st._lr).
function leftRunning(st){if(st._lr)return st._lr;var L=st.seen,ans=null,out=[];
  for(var k=L.length-1;k>=0;k--)if(/^When the .* answered: /.test(L[k].title||'')){ans=L[k];break;}
  var j=ans&&ans.args&&ans.args.LeftRunning;
  if(j){var list=[];try{list=JSON.parse(j)||[];}catch(x){}
    list.forEach(function(b){var id=String(b.id||''),t=(+b.t||0)-T0,src=L.filter(function(x){return x!==ans&&id&&fvArg(x,'backgroundTaskId').trim()===id;})[0]
        ||L.filter(function(x){return x!==ans&&Math.abs(x.start-t)<1500&&/^\s+run_in_background: true/m.test((x.reader||[]).join('\n'));})[0];
      out.push({cmd:String(b.cmd||''),what:String(b.what||''),port:b.port?String(b.port):'',t:t,n:src?src.n:0});});}
  return st._lr=out;}
function lrCount(n){return n+' background command'+(n===1?'':'s');}
function lrLink(r){return r.n?' <a href="#" onclick="return fvGo('+r.n+')">Timeline &#8250;</a>':'';}
// The note at the top of the Conclusion: what was left running, when it started, and the port it keeps busy
function lrNote(st){return leftRunning(st).map(function(r){return '<div class="fvnote lr">&#9888; <b>Still running when the '+esc(agT())+' answered:</b> <code>'+esc(r.cmd)+'</code>'
    +(r.what?' &#183; \u201c'+esc(r.what)+'\u201d':'')+'<div class="lrs">Started in the background at '+clk(r.t)+(r.n?' (step '+r.n+')':'')+' and still running at its answer.'
    +(r.port?' It keeps port '+esc(r.port)+' busy until you stop it.':'')+lrLink(r)+'</div></div>';}).join('');}
// The Overview's line under the result
function lrBar(st){var lr=leftRunning(st);if(!lr.length)return '';var r=lr[0];
  return '<div class="cvres r11 lr" style="--rc:'+CV_COL.warn+'"><span class="r11m">&#9888;</span> <b>Still running when the '+esc(agT())+' answered: '+lrCount(lr.length)+'</b><span class="r11s"> &#183; <code>'+esc(r.cmd)+'</code>'
    +(r.port?' &#183; port '+esc(r.port):'')+(lr.length>1?' &#183; and '+(lr.length-1)+' more':'')+' &#183;'+lrLink(r)+'</span></div>';}
// The Timeline step that started one: a STILL RUNNING tag and a line under it
function lrOf(st,s){return leftRunning(st).filter(function(r){return r.n===s.n;})[0]||null;}
// 0.5.5 (Ayan, 19 Dec 2026): a narrow view (the tool window docked next to the terminal) hides the Timeline's two time
// columns so the step's text gets their room (activity-app.css, max-width 620px); the time stays in the tooltip of the
// step's number and status, and in its details. A wide view (separate window, maximized) is unchanged.
function tlWhen(at,took){return ' title="'+esc(clk(at)+(took?' &#183; '+took:''))+'"';}
function callRow(st,s,k,L,cur,live){
    var mg=msgOf(s);if(mg)return tlfActive()?'':msgRow(st,s,k,L,cur,live,mg);
    var chk=tlChecks(st);if(chk.fold[s.n])return '';   // shown under its pause
    if(tlfActive()&&!tlfMatch(st,s))return '';   // REC-198: the Timeline's filter
    var ak=akind(s),rq=tlReq(st,s,ak),pc=chk.by[s.n],pe=isIJ()&&s.kind==='STOP'&&/^Paused/.test(s.title||'')?pauseEnd(st,st.seen,s):null;
    var rd=chk.rd[s.n]||[],vs=isIJ()&&s.kind==='STOP'&&s.cls?tlVars(s):[],lo=isIJ()?tlLogOut(s):null,lr=isIJ()?lrOf(st,s):null;
    return '<tr class="'+(k===cur?'cur':'')+(live&&st.cur===s?' live':'')+(live&&!st.cur&&k===L.length-1?' last':'')+(isIJ()?' ak'+(ak?' ak-'+(rq?'cmd':ak):'')+' tlclick'+(openId==='s'+s.n?' sel':''):'')+'"'
      +(isIJ()?' data-o="s'+s.n+'" onclick="return tlRowClick(event,'+s.n+')"':'')+'><td class="n"'+tlWhen(s.start,pe?dur(Math.max(0,pe.at-s.start)):st.done(s)?dur(s.ms):'')+'>'+s.n+'</td><td'+tlWhen(s.start,pe?dur(Math.max(0,pe.at-s.start)):st.done(s)?dur(s.ms):'')+'><span class="st '+stCls(st,s)+'">'+stTxt(st,s)+'</span></td><td>'+(rq||tlTitle(s,ak))+preTag(s)+(ak?' <span class="akl">'+(rq?'request':esc(akLabel(ak,s)))+'</span>':'')+(lr?' <span class="lrchip">STILL RUNNING</span>':'')
      +(lr?'<div class="lrl">'+(lr.what?esc(lr.what)+' &#183; ':'')+'started in the background, not stopped by the '+esc(agT())+'</div>':'')
      +(pc?' <span class="rqn">&#183; '+[].concat.apply([],pc).length+' value'+([].concat.apply([],pc).length>1?'s':'')+' checked</span>':'')
      +(rd.length?' <span class="rqn">&#183; '+rd.length+(pc?' other':'')+' read'+(rd.length>1?'s':'')+'</span>':'')
      +(lo?(ak==='lp'?' <span class="rqn">&#183; '+lo.n+' logpoint line'+(lo.n===1?'':'s')+'</span>':' <span class="akl ak-lp lpl">&#9675; '+lo.n+' logpoint line'+(lo.n===1?'':'s')+'</span>')+tlLogOutBox(lo,s.n):'')
      +(pc?tlChecksBox(pc,s.start,pe):'')+(rd.length?tlReadsBox(rd,!!pc):'')
      +(vs.length?(pc||rd.length?'<details class="tlv in"><summary>Variables when it paused ('+vs.length+') <span class="tag obs">OBSERVED</span></summary>'+tlVarsHtml(vs)+'</details>'
        :'<div class="tlv"><div class="tlvh">Variables when it paused <span class="tag obs">OBSERVED</span> <span class="tlvw">&#183; the '+esc(agT())+' read nothing here</span></div>'+tlVarsHtml(vs)+'</div>'):'')
      +'<div class="hidden">'+esc(toolOf(s)||lateLine(s))+'</div>'+(st.done(s)?skipsOf(s).map(function(k){return '<div class="hidden">&#8627; breakpoints not placed in generated '+esc(k.gen)+' (no line numbers)</div>';}).join(''):'')+'</td><td class="t">'+clk(s.start)+'</td><td class="t"'+(pe?' title="Paused until '+clk(pe.at)+(pe.how?', '+esc(pe.how):'')+'"':'')+'>'+(pe?dur(Math.max(0,pe.at-s.start)):st.done(s)?dur(s.ms):'')+'</td></tr>';}
// A session that started after the agent's launch call failed: the recorder's line under the step ("Started 223 s after
// the launch call from the agent (Claude) timed out."; before v0.3-34 "... after Claude's launch call for it ..."), shown in the Timeline (Ayan, 1 Dec 23:07). What was observed, no conclusion.
// REC-224 (0.5.11; Ayan, 21 Dec): a click on a Timeline step opens its details in the popup, IntelliJ recordings only:
// the full title, the time, how long it took, its status and who reported it, the agent's reason, the arguments (with
// Copy) and the result (a long one folded). A click on a link, a button, a fold or selected text inside the row does
// what it did before. The popup follows the row in a live view; Esc or a click outside closes it.
function tlRowClick(ev,n){var t=ev&&ev.target;
  if(t&&t.closest&&t.closest('a,button,summary,details,input,textarea,select,.tlv,.tlchk,.tlvr,.lrl'))return true;
  if(window.getSelection&&String(window.getSelection())!=='')return true;
  // the row is drawn again when the popup opens, so the click must not reach the page's close-on-click-outside
  if(ev&&ev.stopPropagation)ev.stopPropagation();popArea='flow';openD('s'+n);return false;}
function tlSrc(s){var x=(s.src||[]).join('\n');
  return (/agent hook|by the agent/i.test(x)?'<span class="tag agent">AGENT</span> ':'')+(/observed by|read by Agent Debug Recorder/i.test(x)?'<span class="tag obs">OBSERVED</span>':'');}
function tlDet(st,s,rsi){var r=s.reader||[],ia=r.indexOf('Arguments:'),ir=r.indexOf('Result:'),pre,args=[],res;
  if(ia<0&&ir<0){pre=[];res=r;}else{var a0=ia<0?ir:ia;pre=r.slice(0,a0);args=ia<0?[]:r.slice(ia+1,ir>ia?ir:r.length);res=ir<0?[]:r.slice(ir+1);}
  var dd=function(l){return l.map(function(x){return String(x).replace(/^  /,'');});},si=-1;
  D.steps.some(function(x,i){if(x.n===s.n){si=i;return true;}return false;});
  // the Runtime Sequence shows pauses: only a pause links there
  var why=String(edArg(s,'description')||s.args.purpose||''),blk=si>=0&&s.kind==='STOP'&&s.cls?blockOf(si):null,done=st.done(s),
    links=[(si>=0&&rsi[si])?'<a href="#" onclick="return tlLogGo('+si+')">In Call Log &#8250;</a>':'',blk?'<a href="#" onclick="return tlSeqGo(\''+blk+'\')">In Runtime Sequence &#8250;</a>':''].filter(function(x){return x;});
  var h='<div class="sub"><span class="st '+stCls(st,s)+'">'+stTxt(st,s)+'</span> '+tlSrc(s)+' &#183; '+clk(s.start)+(done?' – '+clk(s.end)+' &#183; took '+dur(s.ms):' &#183; no result yet')+'</div>'
    +((s.src||[]).length?'<div class="sub tlsrc">'+esc(s.src.join(' · '))+'</div>':'')
    +(links.length?'<div class="tldl">'+links.join(' &#183; ')+'</div>':'')
    +(why?'<h3>Why <span class="tag agent">AGENT</span></h3><div class="prose agenttext">'+esc(why)+'</div>':'')
    +(pre.length?'<h3>Recorded</h3><pre>'+esc(pre.join('\n'))+'</pre>':'')
    +(args.length?'<h3>Arguments <button class="xbtn tlcp" onclick="return fvCopy(\'tla'+s.n+'\')" title="Copy the arguments">Copy</button></h3><pre id="tla'+s.n+'">'+esc(dd(args).join('\n'))+'</pre>':'');
  if(done&&res.length){var R2=dd(res);
    h+='<h3>Result</h3>'+(R2.length>20?'<pre>'+esc(R2.slice(0,20).join('\n'))+'</pre><details data-k="tlr'+s.n+'"><summary>Show all ('+R2.length+' lines)</summary><pre>'+esc(R2.slice(20).join('\n'))+'</pre></details>'
      :'<pre>'+esc(R2.join('\n'))+'</pre>');}
  else if(!done)h+='<div class="sub">The result is not in yet.</div>';
  return {t:'Step '+s.n+' &#183; '+esc(s.title),h:h};}
function tlLogGo(si){openD(null);if(typeof avOn!=='undefined'&&avOn)avSet(null,'ad');else{p1Folded=false;lgFolded=false;draw(window.__T);}
  setTimeout(function(){var li=[].slice.call(document.querySelectorAll('#p1log li[data-o]')).filter(function(e){return (e.getAttribute('onclick')||'').indexOf(','+si+')')>0;})[0];
    if(!li){adToast('Not found in the Call Log');return;}li.scrollIntoView({block:'center',behavior:'smooth'});li.click();},120);return false;}
function tlSeqGo(b){openD(null);if(typeof avOn!=='undefined'&&avOn)avSet(null,'rs');else{rsFolded=false;draw(window.__T);}
  setTimeout(function(){var e=document.getElementById(b);if(!e){adToast('Not found in the Runtime Sequence');return;}e.scrollIntoView({block:'center',behavior:'smooth'});openD(b);},120);return false;}
function lateLine(s){var l=(s.reader||[]).filter(function(x){return /^Started (\d+ s after|while) (Claude's launch call|the launch call from the agent)/.test(x);})[0];
  return l?l.replace(/^Started /,'').replace(/\.$/,''):'';}
// A message between you and the agent (1 Dec 2026, Ayan; sample Sample-conversation-flow-red.html): the agent's in red,
// yours in blue, each with its text in a bubble. The newest entry glows while the view is live (or replaying): its message
// "waiting for you", yours "just received". Once a newer entry is there the glow goes; the colour and the tag stay.
// A long message folds at 8 lines with "show all" (Ayan, 2 Dec 15:44, v0.3-37): messages are kept whole since v0.3-36,
// and the bubble's line clamp hid the rest with no way to open it, showing the top of a 9th line under the "...".
// msgAll: the messages you opened, by step number; it lasts while the page is open.
var msgAll={},MSG_LINES=8;
function msgLong(text){return text.length>600||text.split('\n').length>MSG_LINES;}
function msgToggle(n){msgAll[n]=!msgAll[n];draw(window.__T);return false;}
// After drawing: a message the guess called long but that fits in 8 lines loses its button and its fold.
function msgFit(){var _pb=document.getElementById('p2b');if(_pb&&!_pb.getClientRects().length)return;   // PERF-2: a hidden Timeline measures 0 and would lose its clipping
  document.querySelectorAll('#p2b .msg.clip').forEach(function(m){var t=m.querySelector('.mt');
  if(t&&t.scrollHeight<=t.clientHeight+1){m.classList.remove('clip');var b=m.parentNode.querySelector('.mm');if(b)b.remove();}});}
// The first drawing can come before the page's fonts are in, when a message measures taller than it is: measure again
// once they are (a saved report is drawn once), and when the window changes size.
if(document.fonts&&document.fonts.ready)document.fonts.ready.then(function(){try{msgFit();}catch(x){}});
window.addEventListener('resize',function(){try{msgFit();}catch(x){}});
function msgRow(st,s,k,L,cur,live,mg){var glow=(live||RPL.on)&&k===L.length-1&&!st.fin&&(RPL.on||st.idle<GLOW_MS),text=(s.reader||[]).join('\n'),
  long=msgLong(text),open=!!msgAll[s.n];
  var tag=mg.claude?esc(AgT())+' &#8594; you':'You &#8594; '+esc(agT()),lrm=/; (\d+ background commands? still running)$/.exec(mg.kind),sub=mg.claude?(mg.permission?'needs your permission':mg.interim?'update, its background task still runs':mg.failed?'turn failed':lrm?'its answer &#183; '+lrm[1]:'your turn'):(mg.prompt?'prompt':'reply');
  return '<tr class="cv '+(mg.claude?'c':'y')+(glow?' glow':'')+(k===cur?' cur':'')+'"><td class="n"'+tlWhen(s.start,'')+'>'+s.n+'</td><td'+tlWhen(s.start,'')+'><span class="st '+stCls(st,s)+'">'+stTxt(st,s)+'</span></td>'
    +'<td><div class="cvh">'+tag+'<span class="wt">&#183; '+sub+'</span>'+(glow?'<span class="gdot"></span><span class="wt">'+(mg.claude?(mg.interim?'waiting for its background task':'waiting for you'):'just received')+'</span>':'')+'</div><div class="msg'+(long&&!open?' clip':'')+'"><div class="mt'+(mg.claude?' md':'')+'">'+(mg.claude?md(text):esc(text))+'</div></div>'
    +(long?'<button class="mm" onclick="event.stopPropagation();return msgToggle('+s.n+')">'+(open?'show less &#9652;':'show all &#9662;')+'</button>':'')+'</td>'
    +'<td class="t">'+clk(s.start)+'</td><td class="t"></td></tr>';}
// ---------- 1 Dec 2026 (Ayan; mockup tool-calls-in-timeline-mockup.html): the tool calls inside the Timeline ----------
// One box "Timeline": each step (Preparation, each pause, the end) holds the calls made in it; its "N calls" button shows
// or hides them. "All calls" shows the flat list of before. A call belongs to the last step that began before it; a
// pause's own wait call belongs to that pause; at the end, everything from the program's end or the clean-up on.
var tlMode='step',gFold={},tlFolded=false,lgFolded=false;   // 1 Dec (Ayan 10:54): every section folds
function GMARK(g){return '\u0001M'+g+'\u0001';}
function GSLOT(g){return '\u0001S'+g+'\u0001';}
function endAt(st,anchors){var from=anchors.length?anchors[anchors.length-1].t:-1,t=null;
  st.seen.forEach(function(s){if(t==null&&s.start>=from&&!anchors.some(function(a){return a.own===s;})&&(s.kind==='CLEANUP'||s.ended||/^Program ended/.test(s.title||'')))t=s.start;});
  return t==null?(D.finish!=null?D.finish:Infinity):t;}
function groupOf(s,A){for(var i=0;i<A.length;i++)if(A[i].own===s)return A[i].g;
  for(var j=A.length-1;j>=0;j--)if(A[j].t<=s.start)return A[j].g;
  return null;}
function timeline(st,c){var A=c.anchors,L=st.seen,G={},top=[],cur=RPL.on&&RPL.i>=0?(rplRows()[RPL.i]||{}).si:-2,live=!!(M&&M.live)&&!st.fin&&!RPL.on;
  if(tlfActive())return tlfList(st,cur,live);
  L.forEach(function(s,k){var g=groupOf(s,A);(g?(G[g]=G[g]||[]):top).push([s,k]);});
  var tbl=function(list){return '<table class="c">'+list.map(function(x){return callRow(st,x[0],x[1],L,cur,live);}).join('')+'</table>';};
  var h=c.h.replace(/\u0001M(\w+)\u0001/g,function(m,g){var n=(G[g]||[]).length;if(!n)return '';
      return '<button class="gcnt'+(gFold[g]?' shut':'')+'" title="Show or hide the calls of this step" onclick="event.stopPropagation();gFold[\''+g+'\']=!gFold[\''+g+'\'];draw(window.__T);return false;"><span class="gf">&#9662;</span>'+n+' call'+(n>1?'s':'')+'</button>';})
    .replace(/\u0001S(\w+)\u0001/g,function(m,g){return (G[g]||[]).length&&!gFold[g]?'<div class="gcalls">'+tbl(G[g])+'</div>':'';});
  return (top.length?'<div class="gcalls">'+tbl(top)+'</div>':'')+h;}
function setTl(m){tlMode=m;draw(window.__T);return false;}
// REC-198 (Ayan, 9 Dec 02:01-02:05, mockup timeline-filter-and-pause-values): a chip per tag of this recording with
// its count, several chips meaning any of them, and a search in each step's title, details and checked values. While a
// filter is on, "By step" is a flat list of the matching steps under the pause they happened at; the step numbers stay.
// Your prompt and the agent's messages have no tag and leave the list. IntelliJ recordings only; reset for a new one.
var TLF={on:{},q:''},TLF_ORDER=['pause','\u25CF breakpoint','\u25CB logpoint','\u25CF removed','debugger','IntelliJ tool','request','command','code','code change','IntelliJ'];
function tlfActive(){return isIJ()&&(TLF.q.trim()!==''||Object.keys(TLF.on).some(function(k){return TLF.on[k];}));}
function tlfKey(st,s){if(msgOf(s))return '';var ak=akind(s);if(!ak)return '';return tlReq(st,s,ak)?'request':akLabel(ak,s);}
function tlfText(st,s){var c=tlChecks(st),t=[s.title].concat(s.reader||[]);Object.keys(s.args||{}).forEach(function(k){t.push(s.args[k]);});
  (c.by[s.n]?[].concat.apply([],c.by[s.n]):[]).forEach(function(p){t.push(p.code+' '+p.value);});
  (c.rd[s.n]||[]).forEach(function(x){t.push(x.title);t=t.concat(x.reader||[]);});return t.join('\n').toLowerCase();}
// REC-209: a step during which logpoints printed counts as "logpoint" too (its own tag stays), so the filter shows a
// logpoint's whole life: set, what it printed, removed
function tlfKeys(st,s){var k=tlfKey(st,s),L=k?[k]:[];if(!msgOf(s)&&isIJ()&&k!=='\u25CB logpoint'&&(tlLogOut(s)||akind(s)==='bpx'&&lpRemovedOnly(s)))L.push('\u25CB logpoint');return L;}
function tlfMatch(st,s){var on=Object.keys(TLF.on).filter(function(k){return TLF.on[k];}),q=TLF.q.trim().toLowerCase(),ks=tlfKeys(st,s);
  return (!on.length||ks.some(function(k){return on.indexOf(k)>=0;}))&&(!q||tlfText(st,s).indexOf(q)>=0);}
function tlfList(st,cur,live){var L=st.seen,chk=tlChecks(st),ctx='Before the first pause',last=null,pn=0,h='';
  L.forEach(function(s,k){if(s.kind==='STOP'&&s.cls){pn++;ctx='Pause '+pn+' &#183; <span class="m">'+esc(s.cls+'.'+s.method+':'+s.line)+'</span>';}
    var r=callRow(st,s,k,L,cur,live);if(!r)return;
    if(ctx!==last){h+=(last===null?'':'</table>')+'<div class="tlfg">'+ctx+'</div><table class="c">';last=ctx;}h+=r;});
  return '<div class="gcalls">'+(last===null?'<div class="tlfe">No step matches the filter.</div>':h+'</table>')+'</div>';}
function tlfToggle(k){TLF.on[k]=!TLF.on[k];draw(window.__T);return false;}
function tlfClear(){TLF={on:{},q:''};var i=document.getElementById('tlfq');if(i)i.value='';draw(window.__T);return false;}
function tlfSearch(v){TLF.q=v;draw(window.__T);}
// The search box is made once and kept, so typing keeps its focus; the chips and the count are drawn again each time.
function tlfDraw(st){var el=document.getElementById('tlf');if(!el)return;if(!isIJ()||!st.seen.length){el.innerHTML='';el.style.display='none';return;}el.style.display='';
  if(!document.getElementById('tlfq'))el.innerHTML='<span class="tlfl">Show</span><span id="tlfc"></span><span class="tlfs">&#128269; <input id="tlfq" type="search" placeholder="Search steps" oninput="tlfSearch(this.value)"></span><span id="tlfr"></span>';
  var chk=tlChecks(st),cnt={},cls={},n=0,shown=0;
  st.seen.forEach(function(s){if(chk.fold[s.n]||msgOf(s))return;n++;if(!tlfActive()||tlfMatch(st,s))shown++;
    tlfKeys(st,s).forEach(function(k,j){if(!cnt[k]){cnt[k]=0;var ak=akind(s);cls[k]=j?'lp':tlReq(st,s,ak)?'cmd':ak;}cnt[k]++;});});
  var keys=Object.keys(cnt).sort(function(a,b){return TLF_ORDER.indexOf(a)-TLF_ORDER.indexOf(b);});
  document.getElementById('tlfc').innerHTML=keys.map(function(k){return '<button class="tlfc ak-'+cls[k]+(TLF.on[k]?' on':'')+'" aria-pressed="'+!!TLF.on[k]+'" onclick="return tlfToggle(\''+k.replace(/'/g,"\\'")+'\')">'+esc(k)+' <span class="tlfn">'+cnt[k]+'</span></button>';}).join('');
  document.getElementById('tlfr').innerHTML=tlfActive()?'<span class="tlfk">'+shown+' of '+n+' steps</span><button class="tlfx" onclick="return tlfClear()">Show all</button>':'';}
// ---------- render ----------
var LAYOUT='__LAYOUT__',rightTab='seq';
function toolOf(s){return s.tool||(s.kind==='INSPECT'?'expand_frame_variable':s.kind==='CLEANUP'?'finish_debug_investigation':'');}
function parts(st){var c=st.cur,P={};if(c&&isLocal(c))c=null;   // a shell command or another own tool is the agent's own work, not a message
  if(st.fin)P.agent=['Finished','',''];else if(st.cur&&isShell(st.cur))P.agent=['Running a command','busy',dur(st.T-st.cur.start)];
  else if(st.cur&&isLocal(st.cur))P.agent=['Working outside the debugger','busy',dur(st.T-st.cur.start)];else if(c)P.agent=['Waiting for response','busy',dur(st.T-c.start)];
  else if(st.seen.length)P.agent=st.idle<1500?['Response received','','']:['Idle · no request','busy',dur(st.idle)];else P.agent=['Starting','',''];
  P.mcp=c&&!st.fin?['Forwarding '+toolOf(c),'busy','']:['Ready','',''];
  P.plugin=c&&!st.fin?(c.kind==='STOP'?['Waiting for a stop','busy',dur(st.T-c.start)]:['Processing '+toolOf(c),'busy',dur(st.T-c.start)]):['Ready','',''];
  var pr=st.program;P.vm=pr==='paused'?['Suspended · '+st.where,'','','sq']:pr==='running'?['Running','','','']:pr==='ended'?['Terminated','','','sq']:['Not running','','',''];
  if(c&&c.kind==='LAUNCH'&&!st.fin)P.vm=['Starting','busy','',''];return P;}
function liveParts(st,cls){return hostText(liveParts0(st,cls));}
function liveParts0(st,cls){var P=parts(st),I=[['agent','Agent',D.agent.client,'var(--agent)'],['mcp','MCP server','stdio · JSON-RPC','var(--accent)'],['plugin','Eclipse plugin','JDT debugger','var(--ok)'],['vm','Target VM',D.title,'var(--warn)']];
  var h='<div class="'+cls+'">';I.forEach(function(x,k){var p=P[x[0]];if(k&&cls==='stage')h+='<div class="ar">&#8644;</div>';
    h+='<div class="pn '+p[1]+'" style="--c:'+x[3]+'"><div class="pt">'+x[1]+'<span class="pv">'+esc(x[2])+'</span></div><div class="ps">'+(p[1]==='busy'?'<span class="ldot" style="--d:var(--c)"></span>':'<i class="'+(p[3]||'')+'"></i>')+'<span class="px">'+esc(p[0])+'</span><span class="pe">'+(p[2]||'')+'</span></div></div>';});
  return h+'</div>';}
var prevFacts={};
function facts(st){var bps=st.fin?[]:Object.keys(st.bps),v={bp:bps.length?bps.join(', '):'none',inv:st.fin?'finished':st.seen.length?'open':'starting',rep:st.fin?'written':'recording'};
  var f=function(k,l){var ch=prevFacts[k]!==undefined&&prevFacts[k]!==v[k];return '<span class="'+(ch?'chg':'')+'">'+l+': <b>'+esc(v[k])+'</b></span>';};
  var h='<div class="facts">'+f('bp','Agent breakpoints')+' &#183; '+f('inv','Investigation')+' &#183; '+f('rep','Report')+'</div>';prevFacts=v;return h;}
function rows(st){var R=[],S=D.steps,mm=D.model||{};
  if(mm.id&&!isIJ()){var ba=[];['mode','skill','model','effort'].forEach(function(x){if(mm[x])ba.push(x+': '+mm[x]);});if(mm.request)ba.push('request: '+mm.request);
    R.push({si:-1,at:-0.5,k:'req',dir:'&#8594;',kl:'Request',m:'begin_debug_investigation',route:'MCP client → MCP server → Eclipse plugin',src:'<span class="tag obs">OBSERVED</span> <span class="tag agent">FROM THE AGENT: request, skill, model, effort</span>',body:ba.join('\n'),d:''});
    R.push({si:-1,at:-0.25,k:'res',dir:'&#8592;',kl:'Response',m:'begin_debug_investigation',route:'Eclipse plugin → MCP server → MCP client',src:'<span class="tag obs">OBSERVED</span>',body:'investigationId: '+mm.id,d:''});}
  S.forEach(function(s,k){if(s.start>st.T||msgOf(s)||isLocal(s))return;var tool=toolOf(s),args=s.args,a=[];
    Object.keys(args).forEach(function(x){if(x!=='Tool'&&x!=='Result')a.push(x+': '+args[x]);});
    var ag=Object.keys(args).filter(function(x){return ['purpose','title','rootCause','fix','notObserved'].indexOf(x)>=0;});
    R.push({si:k,at:s.start,k:'req',dir:'&#8594;',kl:'Request',m:tool,route:'MCP client → MCP server → Eclipse plugin',src:'<span class="tag obs">OBSERVED</span>'+(ag.length?' <span class="tag agent">FROM THE AGENT: '+ag.join(', ')+'</span>':''),body:a.join('\n')||'(no arguments recorded)',d:''});
    if(st.done(s)){
      if(realLaunch(s))R.push({si:k,at:s.end-1,k:'evt',dir:'&#8226;',kl:'Debugger event',m:'Target VM launched',route:'Eclipse plugin → Target VM',src:'<span class="tag obs">OBSERVED</span>',body:'launch: '+D.title+' (debug)',d:''});
      if(s.kind==='STOP'&&s.cls)R.push({si:k,at:s.end-1,k:'evt',dir:'&#8226;',kl:'Debugger event',m:'Breakpoint hit · '+s.cls+'.'+s.method+':'+s.line,route:'Target VM → Eclipse plugin',src:'<span class="tag obs">OBSERVED</span> <span class="tag meas">TIME: WHEN THE TOOL REPORTED IT</span>',body:'location: '+s.cls+'.'+s.method+':'+s.line+'\nthread: '+(s.thread||''),d:''});
      R.push({si:k,at:s.end,k:'res',dir:'&#8592;',kl:'Response',m:tool,route:'Eclipse plugin → MCP server → MCP client',src:'<span class="tag obs">OBSERVED</span>',body:(s.reader||[]).join('\n')||(args.Result||'OK'),d:dur(s.ms)});
      if(s.kind==='CLEANUP')R.push({si:k,at:s.end,k:'evt',dir:'&#8226;',kl:'Debugger event',m:'Cleanup',route:'Eclipse plugin → Target VM',src:'<span class="tag obs">OBSERVED</span>',body:D.cleanup.join('\n'),d:''});}
    else if(st.cur!==s)R.push({si:k,at:(S[k+1]?S[k+1].start:st.T)-1,k:'nr',dir:'&#215;',kl:'No response',m:tool,route:'Eclipse plugin → MCP server → MCP client',src:'<span class="tag obs">OBSERVED</span>',body:'This call never returned a result. A later call started while it was open.',d:''});
    // REC-115: in IntelliJ recordings the gap runs to the next step that is not the agent's own work, and says what
    // filled it: the agent's recorded commands and reads ("Meanwhile, outside the debugger"), or that no call of the agent
    // was recorded. Eclipse recordings keep "Idle".
    var j=k+1;if(isIJ())while(S[j]&&isLocal(S[j]))j++;
    // A gap starts when the last earlier work ended, not the previous step: the agent's command can run on past later
    // steps (ShopFlow-v4: the readiness loop until 6:39, past "Debug session started" at 5:30). IntelliJ only.
    var from=s.end;if(isIJ())for(var q=0;q<k;q++){var e=S[q].end==null?(st.fin?null:st.T):Math.min(S[q].end,st.T);if(e!=null&&S[q].start<=st.T&&e>from)from=e;}
    var nx=S[j],gapEnd=nx?Math.min(nx.start,st.T):st.T,own=isIJ()?S.slice(k+1,j).filter(function(x){return x.start<=st.T;}):[];
    if(st.done(s)&&(!nx||nx.start>from)&&gapEnd-from>=3000&&!(st.fin&&!nx)){
      if(!isIJ())R.push({si:k,at:s.end+1,k:'idle',dir:'&#8230;',kl:'Idle',m:'no request from the agent',route:'MCP client',src:'<span class="tag meas">MEASURED</span>',body:'No request for '+dur(gapEnd-s.end)+'.',d:dur(gapEnd-s.end)});
      else if(own.length)R.push({si:k,at:from+1,k:'idle',dir:'&#8230;',kl:'Meanwhile',m:'outside the debugger',route:'MCP client',src:'<span class="tag obs">OBSERVED</span>',
        body:'The '+agT()+' ran '+own.length+' '+(own.every(isShell)?'command':'call')+(own.length>1?'s':'')+' of its own:\n'+own.map(function(x){return '\u2022 '+dtitle(x).replace(/^Agent( \([^)]*\))? /,'')+(x.end!=null?' ('+dur(x.end-x.start)+')':' (running)');}).join('\n'),d:dur(gapEnd-from)});
      else R.push({si:k,at:from+1,k:'idle',dir:'&#8230;',kl:'No request',m:'the '+agT()+' was working, no recorded call',route:'MCP client',src:'<span class="tag meas">MEASURED</span>',body:'No request and no recorded call of the '+agT()+' for '+dur(gapEnd-from)+'.',d:dur(gapEnd-from)});}});
  R.forEach(function(r){r.route=hostText(r.route);});R.sort(function(a,b){return a.at-b.at;});return R;}
var seenRows=0;
function clk10(ms){ms=Math.max(0,ms);var s=ms/1000,m=Math.floor(s/60);s-=m*60;return m+':'+(s<10?'0':'')+s.toFixed(1);}
function calllog(st,det){var R=rows(st),h='<div class="logbox"><div class="logsc" id="logsc"><ol class="lg">';
  R.forEach(function(r,i){var key='r'+r.k+Math.round(r.at);det[key]={t:r.kl+' &#183; <span style="font-family:var(--mono)">'+esc(r.m)+'</span>',h:'<div style="margin-top:6px">'+r.src+'</div><div class="sub">'+clk10(r.at)+' &#183; '+esc(r.route)+(r.d?' &#183; '+r.d:'')+'</div><pre>'+esc(r.body)+'</pre>'};
    h+='<li class="c-'+r.k+(i===R.length-1&&(!st.fin||RPL.on)?' cur':'')+(i>=seenRows&&seenRows>0?' new':'')+(openId===key?' sel':'')+'" data-o="'+key+'" onclick="openD(\''+key+'\')"><span class="t">'+clk10(r.at)+'</span><span class="dir">'+r.dir+'</span><span><span class="kd">'+(r.kl==='Debugger event'?'Event':r.kl)+'</span></span><span class="rt" title="'+esc(r.route)+'">'+esc(r.route.replace(/MCP client/g,'client').replace(/MCP server/g,'server').replace(/Eclipse plugin/g,'plugin').replace(/Target VM/g,'VM')).replace(/ → /g,' &#8594; ')+'</span><span class="m">'+esc(r.m).replace(/_/g,'_<wbr>')+'</span><span class="d">'+r.d+'</span>'+hopLines(r)+'</li>';});
  seenRows=R.length;
  return {h:h+'</ol><div class="notrec">Not recorded, so not shown: the prompt as typed, the agent&#39;s reasoning and other tools, the HTTP request that reached the breakpoint.</div></div></div>',n:R.length};}
function agentName(){var c=String(D.agent.client||'').trim(),sp=c.indexOf(' '),id=sp>0?c.slice(0,sp):c;
  return {name:id.split(/[-_]/).filter(Boolean).map(function(w){return w.charAt(0).toUpperCase()+w.slice(1);}).join(' '),ver:sp>0?c.slice(sp+1):''};}
function chip(k,label,v){return '<span class="ach '+k+'"><span class="k">'+label+'</span><span class="v">'+esc(v)+'</span></span>';}
// fix3b (REC-131, mockup item 2): when it started, when the debugging finished and when the recording ended, under the prompt
function timesLine(){var d=isIJ()?debugTimes():null;if(!d)return '';
  return '<div class="dtimes" title="Recorded by '+(isIJ()?'the recorder':'Eclipse')+'">Started <b>'+esc(d.from)+'</b> &#183; Debugging finished <b>'+esc(d.to)+'</b>'+(d.recTo?' &#183; Recording ended <b>'+esc(d.recTo)+'</b>':'')+'</div>';}
function headHTML(){var q=String(D.request||''),long=q.length>150||q.split('\n').length>2,a=agentName();
  return '<div class="prompt'+(promptAll?' all':'')+'"><div class="lbl">Prompt'+(D.model&&D.model.requestExact===false?' <span class="pn2">as passed on by the agent</span>':'')+'</div><div class="ptxt">'+esc(q)+'</div>'
    +(long?'<button class="pm" onclick="promptAll=!promptAll;draw(window.__T);return false;">'+(promptAll?'show less &#9652;':'show all &#9662;')+'</button>':'')+timesLine()+'</div>'
    +(isIJ()?'':agentDetails(a))   // REC-189: in IntelliJ recordings at the top of the Overview (ovTop)
    +(M.dropped>0?'<span class="tag" style="color:var(--bad);margin-left:0">'+M.dropped+' EVENTS NOT RECORDED</span>':'')+'</div>';}
// 1 Dec 11:03 (Ayan): the agent's facts (agent, model, skill, effort) in a section of their own, "Agent details", folded
// by default; folded, its header still says them in one line.
// fix3c (REC-133, REC-135, course-run findings 6, 8, 9): router or direct mode and refused calls by cause, from the
// recorded calls (OBSERVED, no "reported by the agent" mark), as chips in the top bar and lines in Agent details
function mcpTitle(){return 'IntelliJ MCP: '+M.mcpMode+', from the recorded calls: '+M.mcpRouter+' through execute_tool (router), '+M.mcpDirect+' direct; first call at step '+M.mcpFirstStep;}
function mcpChips(){if(!M)return '';
  return (M.mcpMode&&!isIJ()?'<span class="chip mcpm" title="'+esc(mcpTitle())+'">'+esc(M.mcpMode.toUpperCase())+'</span>':'')
    +(M.refusedCount?'<span class="chip refc" title="'+esc('Refused: '+(M.refusedCauses||'')+'. Click: which calls, why, and what the agent did next')+'" onclick="return refToggle()">'+M.refusedCount+' CALL'+(M.refusedCount===1?'':'S')+' REFUSED '+(refOpen?'&#9652;':'&#9662;')+'</span>':'');}
// REC-153 (P9, Ayan 7 Dec 14:43: "1 refused, user has no clue"): the chip opens a list of the refused calls: the step
// (a link to it in the Timeline), the cause and what it means, and the agent's next step
var refOpen=false;
function refToggle(){refOpen=!refOpen;draw(window.__T||0);return false;}
function refList(){if(!refOpen||!M||!M.refusals||!M.refusals.length||!D||!D.steps)return '';
  return '<div class="refl"><div class="refh">Refused calls <span class="refs">a call can be refused and the '+esc(agT())+' goes on; each one, why, and what came next</span></div>'
    +M.refusals.map(function(f){var s=D.steps[f.n-1],nx=D.steps[f.n];
      return '<div class="refr">'+fvStepLink(f.n)+' <span class="reft">'+esc(s?s.title:'')+'</span> &#183; <b>'+esc(f.cause)+'</b>: '+esc(f.meaning)
        +(nx?' <span class="refn">Next: '+fvStepLink(nx.n)+' '+esc(nx.title)+'</span>':'')+'</div>';}).join('')+'</div>';}
// REC-179 (Ayan 8 Dec 01:22): whether the agent loaded the debugging skill, from its Skill tool calls (OBSERVED).
// fix21-4 (Ayan 02:07): IntelliJ's own ij-debugger skill (router mode) is fine next to ours, not "instead":
// "intellij-debugging", "intellij-debugging · also ij-debugger", "Only ij-debugger: not the recorder's rules";
// another IDE's debugging skill (eclipse-debugger) is "instead"; none by the end of the run is "Not loaded".
function skillLine(){if(!isIJ()||!D||!D.steps)return '';
  var used=D.steps.filter(function(s){return s.tool==='Skill';}).map(function(s){return {n:s.n,name:String(fvArg(s,'skill')||s.title.replace(/^Load skill /,'')).trim()};});
  var pick=function(re){return used.filter(function(u){return re.test(u.name);})[0];};
  // REC-222: the skill is agent-debug-recorder since 0.5.10 (intellij-debugging before; both are ours)
  var ours=pick(/(^|:)(agent-debug-recorder|intellij-debugging)$/i),ij=pick(/(^|:)ij-debugger$/i),
      other=used.filter(function(u){return /debug/i.test(u.name)&&!/(^|:)(agent-debug-recorder|intellij-debugging|ij-debugger)$/i.test(u.name);})[0],v;
  if(ours)v='<span class="sko">&#10003;</span> '+esc(ours.name.replace(/^.*:/,''))+' '+fvStepLink(ours.n)+(ij?' &#183; also ij-debugger '+fvStepLink(ij.n):'');
  else if(ij)v='<span class="skw">!</span> Only ij-debugger: not the recorder&#39;s rules '+fvStepLink(ij.n);
  else if(other)v='<span class="skw">!</span> '+esc(other.name)+' instead '+fvStepLink(other.n);
  else if(D.finish!=null)v='<span class="skw">!</span> Not loaded';
  else return '';
  return '<div class="arec"><span class="tag obs">OBSERVED</span> <b>Debugging skill:</b> '+v+'</div>';}
function recordedLines(){if(!M)return '';
  return skillLine()+(M.mcpMode&&!isIJ()?'<div class="arec"><span class="tag obs">OBSERVED</span> <b>IntelliJ MCP:</b> '+esc(M.mcpMode)+' &#183; '+M.mcpRouter+' call'+(M.mcpRouter===1?'':'s')+' through execute_tool (router), '+M.mcpDirect+' direct &#183; first at step '+M.mcpFirstStep+'</div>':'')
    +(M.refusedCount&&!(isIJ()&&M.usage&&M.usage.calls)?'<div class="arec"><span class="tag obs">OBSERVED</span> <b>Refused calls:</b> '+esc(M.refusedCauses||String(M.refusedCount))+'</div>':'');}
function agentDetails(a){var v=[a.name?a.name+(a.ver?' '+a.ver:''):'',D.agent.model||'',D.agent.skill||'',D.agent.effort?'effort '+D.agent.effort:''].filter(function(x){return x;});
  // REC-162 (Ayan, 7 Dec 18:45): tokens and cost in the same box as the agent's details; the cost also in the folded line
  var rec=recordedLines()+(isIJ()&&typeof cvUsage==='function'?cvUsage(window.__st||null):'');if(!v.length&&!rec)return '';
  if(M&&M.usage&&M.usage.calls)v.push('about $'+(+M.usage.costUsd).toFixed(2));
  return '<section class="part agsec'+(agFolded?' folded':'')+'" id="ag" title="The agent reported these itself; '+(isIJ()?'the recorder':'Eclipse')+' cannot verify them"><div class="phd" onclick="agFolded=!agFolded;draw(window.__T)"><span class="fold">&#9662;</span><b>Agent details</b><span class="secsub">as the agent reported them</span>'+(agFolded?'<span class="p1sum">'+esc(v.join(' · '))+'</span>':'')+'</div>'
    +'<div class="ainfo"><div class="arow">'+(a.name?chip('an','Agent',a.name+(a.ver?' '+a.ver:'')):'')+(D.agent.model?chip('md','Model',D.agent.model):'')+(D.agent.skill?chip('sk','Skill',D.agent.skill):'')+(D.agent.effort?chip('ef','Effort',D.agent.effort):'')+'</div>'+rec+'</div></section>';}
function setTab(t){rightTab=t;draw(window.__T||0);return false;}
var RPL={on:false,i:-1,timer:null,speed:1400},hlKey=null,lastRowKey=null,animOn=true;
function blockOf(k){var S=D.steps,s=S[k];if(!s)return null;
  if(s.kind==='CLEANUP')return 'fin';
  var pi=-1;for(var j=0;j<=k;j++){if(S[j].kind==='STOP'&&S[j].cls)pi++;}
  if(s.kind==='STOP')return s.cls?'p'+pi:(pi>=0?null:null);
  if(pi<0)return 'prep';return 'p'+pi;}
function rowClick(key,si){var b=si<0?null:blockOf(si);hlKey=b;openD(key);var e=b&&document.getElementById(b);if(e)e.scrollIntoView({block:'nearest',behavior:'smooth'});return false;}
function stageHTML(){return hostText(stageHTML0());}
function stageHTML0(){return '<div class="stage'+(msgDots?' dots':'')+'" id="stage"><svg class="wire" id="wire" aria-hidden="true"></svg>'
 +'<div class="lane a"><div class="lh">Agent</div><div class="nd" id="n-agent"><div class="nt">MCP client</div><div class="nv">'+esc(D.agent.client)+'</div><div class="nm">Model: '+esc(D.agent.model)+' <span class="fa">from the agent</span></div><div class="ns" id="st-agent"></div></div></div>'
 +'<div></div><div class="lane b"><div class="lh">Agentic Debugger for Eclipse</div>'
 +'<div class="nd" id="n-mcp"><div class="nt">MCP server</div><div class="nv">stdio &#183; JSON-RPC</div><div class="ns" id="st-mcp"></div></div>'
 +'<div class="nd" id="n-plugin"><div class="nt">Eclipse plugin</div><div class="nv">Bridge &#183; JDT debugger</div><div class="ns" id="st-plugin"></div></div>'
 +'<div class="nd" id="n-vm"><div class="nt">Target VM</div><div class="nv">'+esc(D.title)+'</div><div class="ns" id="st-vm"></div></div></div>'
 +'<div class="pk" id="pk"></div></div>'
 +'<div class="mstrip idle" id="mstrip">No message on the wire</div>'
 +'<div class="mflg"><span>Colour = sender:</span><span><i style="background:var(--agent)"></i>MCP client</span><span><i style="background:var(--accent)"></i>MCP server</span><span><i style="background:var(--ok)"></i>Eclipse plugin</span><span><i style="background:var(--warn)"></i>Target VM</span>'
 +'<label title="Show a dot on the wire and the message text under the diagram, so the boxes stay readable"><input type="checkbox" id="mdots"'+(msgDots?' checked':'')+' onchange="setDots(this.checked)"> Messages as dots</label></div>';}
// Messages as dots (30 Nov, off by default): a dot travels on the wire and the text is in a strip under the diagram,
// so the moving message never covers the boxes.
var msgDots=false;
function setDots(on){msgDots=!!on;var b=document.getElementById('mdots');if(b)b.checked=msgDots;mfKey=null;draw(window.__T);return false;}
function strip(h){var e=document.getElementById('mstrip');if(!e)return;
  if(!h){e.className='mstrip idle';e.style.removeProperty('--s');e.innerHTML='No message on the wire';return;}
  e.className='mstrip';e.style.setProperty('--s',SCOL[h[0]]);
  e.innerHTML='<span class="k">'+h[2]+' &#183; '+LINK[h[0]+'>'+h[1]]+'</span><span class="hf">'+HOPN[h[0]]+'</span>&#8594;<span class="ht" style="--s2:'+SCOL[h[1]]+'">'+HOPN[h[1]]+'</span><span class="m">'+esc(h[3][0])+(h[3][1]?' <i>'+esc(h[3][1])+'</i>':'')+'</span>';}
function ns(id,t,cls,el){var e=document.getElementById('st-'+id);if(e)e.innerHTML='<i class="'+(cls||'')+'"></i><span class="tx">'+esc(t).replace(/([._])/g,'$1<wbr>')+'</span><span class="el">'+(el||'')+'</span>';}
function rectOf(id,b){var r=document.getElementById('n-'+id).getBoundingClientRect();return {l:r.left-b.left,t:r.top-b.top,r:r.right-b.left,b:r.bottom-b.top,cx:(r.left+r.right)/2-b.left,cy:(r.top+r.bottom)/2-b.top};}
function edgePt(a,o){var dx=o.cx-a.cx,dy=o.cy-a.cy;if(Math.abs(dx)>Math.abs(dy)*1.2)return {x:dx>0?a.r:a.l,y:Math.max(a.t+8,Math.min(a.b-8,a.cy+dy*0.25))};return {x:Math.max(a.l+8,Math.min(a.r-8,a.cx+dx*0.25)),y:dy>0?a.b:a.t};}
// ---------- the message on the wire (30 Nov): one hop at a time, each with its own text, in the colour of the box
// that sends it. The bridge command and whether the program's JVM was used come from the step's technical lines
// ("Bridge: ...", "TargetVM: used", written by the MCP server from what it actually sent and what Eclipse said).
// Reports without those lines (before activity-app-23) show the tool name and today's guess for the VM hop.
var LINK={'agent>mcp':'JSON-RPC','mcp>agent':'JSON-RPC','mcp>plugin':'Bridge','plugin>mcp':'Bridge','plugin>vm':'JDT debugger','vm>plugin':'JDT event'};
var SCOL={agent:'var(--agent)',mcp:'var(--accent)',plugin:'var(--ok)',vm:'var(--warn)'},HOPN={agent:'client',mcp:'server',plugin:'plugin',vm:'VM'};
function isLaunchTool(t){return /^(start_debug_session|start_java_application|start_junit_test|restart_debug_session)$/.test(t);}
function usesVm(s,t){if(!s)return false;var a=s.args||{};if(a.TargetVM)return a.TargetVM==='used';if(a.Bridge)return false;
  return s.kind==='LAUNCH'||/wait_for_stop|control_debug_session|start_java_application|finish_debug|expand_frame_variable|get_frame_variables|get_stack_frames|evaluate_expression/.test(t);}
function vmAsk(t,s){var a=(s&&s.args)||{};
  if(isLaunchTool(t))return ['launch in debug mode',''];
  if(t==='wait_for_stop')return ['wait for a breakpoint',''];
  if(t==='control_debug_session'){var x=String(a.action||'').toLowerCase().replace(/_/g,' ');return [!x||x==='resume'?'resume the thread':x,a.threadIndex!=null&&a.threadIndex!==''?'thread '+a.threadIndex:''];}
  if(t==='expand_frame_variable')return ['read variable',a.path||''];
  if(t==='get_frame_variables')return ['read variables',''];
  if(t==='evaluate_expression')return ['evaluate',a.expression||''];
  if(t==='get_stack_frames')return ['read the call stack',''];
  if(t==='get_debug_threads')return ['list threads',''];
  if(t==='finish_debug_investigation')return ['end the program',''];
  return [t,''];}
function vmBack(t,s){var a=(s&&s.args)||{};
  if(t==='control_debug_session')return ['done',''];
  if(t==='expand_frame_variable')return ['values',a.path||''];
  if(t==='get_frame_variables')return ['values',''];
  if(t==='evaluate_expression')return ['value',''];
  if(t==='finish_debug_investigation')return ['ended',''];
  return ['done',''];}
function titleSplit(title){var t=String(title||''),i=t.indexOf(': ');return i>0?[t.slice(0,i),t.slice(i+2)]:[t,''];}
function hopsFor(r){var s=r.si>=0?D.steps[r.si]:null,t=r.m,H=[],a=(s&&s.args)||{},vm=usesVm(s,t);
  if(r.k==='req'){H.push(['agent','mcp','request',['tools/call '+t,'']]);H.push(['mcp','plugin','request',[a.Bridge?a.Bridge.split(',')[0].trim():t,'']]);
    if(vm)H.push(['plugin','vm','request',vmAsk(t,s)]);}
  else if(r.k==='evt'){if(/Breakpoint/.test(t))H.push(['vm','plugin','event',['breakpoint hit',s&&s.cls?s.cls+':'+s.line:'']]);
    else if(/launched/.test(t))H.push(['vm','plugin','event',['started',D.title]]);
    else if(/Cleanup/.test(t)&&D.cleanup.some(function(c){return /^JVM ended: true/.test(c);}))H.push(['plugin','vm','request',['terminate',D.title]]);}
  else if(r.k==='res'){if(vm&&t!=='wait_for_stop'&&!(s&&s.kind==='LAUNCH')&&!isLaunchTool(t))H.push(['vm','plugin','answer',vmBack(t,s)]);
    H.push(['plugin','mcp','answer',[s&&s.status==='FAILED'?'FAILED':'OK','']]);var sp=titleSplit(s?s.title:t);H.push(['mcp','agent','answer',['result: '+sp[0],sp[1]]]);}
  else if(r.k==='nr')H.push(['mcp','agent','answer',['no result','']]);
  return H;}
function hopLines(r){var H=hopsFor(r);if(!H.length)return '';
  return '<div class="hps">'+H.map(function(x){return '<div class="hp"><span class="hf" style="--s:'+SCOL[x[0]]+'">'+HOPN[x[0]]+'</span><span class="ha">&#8594;</span><span class="ht" style="--s:'+SCOL[x[1]]+'">'+HOPN[x[1]]+'</span><span class="hm" title="'+esc(x[3][0]+(x[3][1]?' ('+x[3][1]+')':''))+'">'+esc(x[3][0])+(x[3][1]?' <i>'+esc(x[3][1])+'</i>':'')+'</span></div>';}).join('')+'</div>';}
var mfKey=null,mfTimer=null,stageAt='';
function updStage(st,R){var stg=document.getElementById('stage');if(!stg)return;stg.classList.toggle('dots',msgDots);var _p1=document.querySelector('#ad .p1l');if(_p1)_p1.classList.toggle('dotsmode',msgDots);var vn=document.querySelector('#n-vm .nv');if(vn&&vn.textContent!==D.title)vn.textContent=D.title;var P=parts(st);
  var cls=function(id,c){var n=document.getElementById('n-'+id);n.classList.remove('busy','wait');if(c)n.classList.add(c);},done=st.fin&&!RPL.on,sh=st.cur&&!done&&isShell(st.cur),on=st.cur&&!done&&!sh;
  cls('agent',done?null:on?'wait':sh||st.seen.length?'busy':null);   // the agent glows while it thinks and waits while its call is out
  cls('mcp',on?'busy':null);cls('plugin',on?(st.cur.kind==='STOP'?'wait':'busy'):null);cls('vm',P.vm[1]==='busy'?'busy':null);
  if(st.program==='paused'&&!st.fin)document.getElementById('n-vm').classList.add('busy','susp');else document.getElementById('n-vm').classList.remove('susp');
  // a short status beside each title; the tool itself is on the moving message and in All tool calls
  ns('agent',done?'Finished':on?'Waiting':sh?'Running a command':st.seen.length?'Thinking':'Starting','',on||sh?dur(st.T-st.cur.start):'');
  ns('mcp',on?'Forwarding':'Ready');ns('plugin',on?(st.cur.kind==='STOP'?'Waiting':'Processing'):'Ready','',on&&st.cur.kind==='STOP'?dur(st.T-st.cur.start):'');
  var ps=document.getElementById('st-plugin');if(ps)ps.title=on&&st.cur.kind==='STOP'?'Waiting for the program to stop at a breakpoint':'';
  ns('vm',P.vm[1]==='busy'?'Starting':st.program==='paused'?'Suspended':st.program==='running'?'Running':st.program==='ended'?'Terminated':'Not running',
    st.program==='paused'?'sus':st.program==='running'?'run':st.program==='ended'?'term':'');
  var vs=document.getElementById('st-vm');if(vs)vs.title=P.vm[0];
  var r=R.length?R[R.length-1]:null,w=document.getElementById('wire'),pk=document.getElementById('pk'),b=stg.getBoundingClientRect();
  // Agent Debug Recorder for IntelliJ (Ayan, 1 Dec 16:34; report/ORIGIN.md): the diagram moved or changed size (the tool
  // window was dragged, the window resized, a tab or the view changed): the message is placed again for where it is now.
  // A hidden diagram (another tab) is not measured: the message is placed once it is shown again.
  if(!b.width){mfKey=null;stageAt='';clearTimeout(mfTimer);return;}
  var sk=Math.round(b.left)+','+Math.round(b.top+window.scrollY)+','+Math.round(b.width)+','+Math.round(b.height);if(sk!==stageAt){stageAt=sk;mfKey=null;}
  w.setAttribute('viewBox','0 0 '+b.width+' '+b.height);
  var H=r&&!done&&(r.k!=='res'||st.T-r.at<4000||RPL.on)&&!(r.k==='req'&&!st.cur&&!RPL.on)?hopsFor(r):[];
  if(!H.length){w.innerHTML='';pk.style.opacity=0;mfKey=null;clearTimeout(mfTimer);strip(null);return;}
  var key=r.k+r.at+'/'+r.si+(msgDots?'d':'p');if(key===mfKey)return;mfKey=key;clearTimeout(mfTimer);
  var dt=RPL.on?Math.max(380,Math.min(700,RPL.speed/(H.length+.4))):650,i=animOn?0:H.length-1;
  (function hop(){if(mfKey!==key)return;var h=H[i],A=rectOf(h[0],b),Z=rectOf(h[1],b),p1=edgePt(A,Z),p2=edgePt(Z,A),col=SCOL[h[0]];
    w.innerHTML='<defs><marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="10" markerHeight="10" markerUnits="userSpaceOnUse" orient="auto"><path d="M0 0L10 5L0 10Z" style="fill:'+col+'"/></marker></defs><line class="flow" x1="'+p1.x+'" y1="'+p1.y+'" x2="'+p2.x+'" y2="'+p2.y+'" style="stroke:'+col+'" stroke-width="3" marker-end="url(#ah)"/>';
    pk.innerHTML='<span class="hop">'+h[2]+' &#183; '+LINK[h[0]+'>'+h[1]]+'</span><span class="m">'+esc(h[3][0])+'</span>'+(h[3][1]?'<span class="d">('+esc(h[3][1])+')</span>':'');
    pk.style.background=col;pk.style.opacity=1;strip(h);
    var put=function(p,an){pk.style.transition=an?'transform '+(dt*0.8/1000)+'s ease-in-out':'none';pk.style.transform='translate('+(p.x-pk.offsetWidth/2)+'px,'+(p.y-pk.offsetHeight/2)+'px)';};
    if(!animOn){put(p2,false);return;}
    put(p1,false);void pk.offsetWidth;put(p2,true);
    mfTimer=setTimeout(function(){var n=document.getElementById('n-'+h[1]);if(n){n.classList.remove('hit');void n.offsetWidth;n.classList.add('hit');}i++;if(i<H.length)hop();},dt);})();
}
// 0.5.5 (Ayan, 19 Dec 2026): one replay, every call; "debugger events only" skipped steps the tabs still showed
function rplRows(){return rows(state(D.finish+10));}
function rplShow(i){if(rplIdeOff())return;var R=rplRows();if(!R.length)return;RPL.i=Math.max(0,Math.min(R.length-1,i));RPL.on=true;var r=R[RPL.i];hlKey=blockOf(r.si);window.__T=r.at+1;draw(r.at+1);
  if(follow||!M||M.live)rplFollow();}
// 0.5.5 (Ayan, 19 Dec 2026): an IntelliJ recording is replayed in its HTML report only; the IDE's view keeps Open report.
// The report's replay follows the current step in the tab you have open (Timeline: its row; Communication: the call-log
// row; Runtime sequence: the current box); One page as before, its card. Scrolling by hand while it plays turns Follow off.
// The call log (Communication and Call Log) follows inside its own box, the current row in its middle, so the diagram
// above it stays where it is
function rplLogFollow(){var b=document.getElementById('logsc'),r=b&&b.querySelector('li.cur');if(r)b.scrollTop=r.offsetTop-b.clientHeight/2;}
function rplIdeOff(){return isIJ()&&!!M&&!!M.live;}
// 0.5.6 (CI, 19 Dec 2026): the scroll waits for the next frame. Changing tab (avRestore) puts the page back where it
// was with window.scrollTo now and once more in the next frame; a step shown right after the tab change (Play, Next)
// started its scroll first, and that second scrollTo cancelled it, so the row stayed out of view. A frame callback
// registered later runs later in the same frame, so the follow scroll now comes after the tab's.
function rplFollow(){if(avOn&&avTab==='ad'){rplLogFollow();return;}
  var go=function(){var sel=avOn?{tl:'#p2b tr.cur',rs:'#seqbox .cur'}[avTab]:null,
      e=sel?document.querySelector(sel):(hlKey&&document.getElementById(hlKey));
    if(!e&&avOn&&avTab==='tl'&&hlKey)e=document.getElementById(hlKey);if(!e)return;
    e.scrollIntoView({block:sel?'center':'nearest',behavior:'smooth'});};
  if(window.requestAnimationFrame)requestAnimationFrame(go);else go();}
function rplHand(){if(!RPL.timer||!follow||!M||M.live)return;follow=false;var c=document.getElementById('rplf');if(c)c.checked=false;}
window.addEventListener('wheel',rplHand,{passive:true});window.addEventListener('touchmove',rplHand,{passive:true});
window.addEventListener('keydown',function(ev){if(/^(PageUp|PageDown|ArrowUp|ArrowDown|Home|End)$/.test(ev.key))rplHand();});
function rplStop(){if(RPL.timer){clearInterval(RPL.timer);RPL.timer=null;}}
function rplPlay(){if(RPL.timer){rplStop();draw(window.__T);return false;}if(!RPL.on||RPL.i>=rplRows().length-1)RPL.i=-1;rplShow(RPL.i+1);
  RPL.timer=setInterval(function(){if(RPL.i>=rplRows().length-1){rplStop();draw(window.__T);return;}rplShow(RPL.i+1);},RPL.speed);draw(window.__T);return false;}
function rplExit(){rplStop();RPL.on=false;RPL.i=-1;hlKey=null;lastRowKey=null;var t=nowT();window.__T=t;draw(t);return false;}
function scrubBar(st){var e=document.getElementById('scrub');if(!e)return;if((!st.fin&&!RPL.on)||rplIdeOff()){e.innerHTML='';return;}
  var R=rplRows(),N=R.length,i=RPL.on?RPL.i:N-1,r=R[i]||{};
  var ticks=R.map(function(x,k){return x.k==='evt'&&/Breakpoint/.test(x.m)?'<i style="left:'+(N>1?k/(N-1)*100:0)+'%" title="'+esc(x.m)+'"></i>':'';}).join('');
  var inp=e.querySelector('input');if(inp&&+inp.max===N-1){if(document.activeElement!==inp)inp.value=i;e.querySelector('.sbv').innerHTML=clk10(r.at||0)+' &#183; '+esc((r.kl==='Debugger event'?'':r.kl+' ')+(r.m||''));return;}
  e.innerHTML='<div class="sb"><span class="sbl">Drag to any moment</span><div class="sbt"><input type="range" min="0" max="'+(N-1)+'" value="'+i+'" oninput="rplStop();rplShow(+this.value)"><div class="tk">'+ticks+'</div></div><span class="sbv">'+clk10(r.at||0)+' &#183; '+esc((r.kl==='Debugger event'?'':r.kl+' ')+(r.m||''))+'</span></div>';
}
function p1Controls(st){if(!st.fin&&!RPL.on)return '<div class="ctl"><label><input type="checkbox" '+(animOn?'checked':'')+' onchange="animOn=this.checked;document.body.classList.toggle(\'still\',!animOn)"> Animation</label></div>';
  if(rplIdeOff())return '';
  var N=rplRows().length;
  return '<div class="ctl"><button onclick="rplStop();rplShow(RPL.i-1);return false;"'+(RPL.i<=0?' disabled':'')+'>Previous</button><button class="p" onclick="return rplPlay()">'+(RPL.timer?'Pause':'Play')+'</button><button onclick="rplStop();rplShow(RPL.i+1);return false;"'+(RPL.i>=N-1?' disabled':'')+'>Next</button><button onclick="rplStop();rplShow(0);return false;">Restart</button>'
   +'<select onchange="RPL.speed=+this.value;if(RPL.timer){rplStop();rplPlay();}"><option value="2600"'+(RPL.speed===2600?' selected':'')+'>0.5&#215;</option><option value="1400"'+(RPL.speed===1400?' selected':'')+'>1&#215;</option><option value="700"'+(RPL.speed===700?' selected':'')+'>2&#215;</option><option value="350"'+(RPL.speed===350?' selected':'')+'>4&#215;</option><option value="175"'+(RPL.speed===175?' selected':'')+'>8&#215;</option></select>'
   +'<label><input type="checkbox" '+(animOn?'checked':'')+' onchange="animOn=this.checked;document.body.classList.toggle(\'still\',!animOn)"> Animation</label>'
   +(M&&!M.live?'<label title="While the replay runs, keep the current step in view, in the tab you have open. Scrolling by hand turns it off."><input type="checkbox" id="rplf" '+(follow?'checked':'')+' onchange="follow=this.checked;if(follow&&RPL.on)rplFollow()"> Follow</label>':'')+'<span class="sp"></span>'
   +(RPL.on?'<button onclick="return rplExit()">Exit replay</button>':'')+'<span class="cnt2">'+(RPL.on?(RPL.i+1)+' of '+N:N+' entries')+'</span></div>';}
// IntelliJ's live view (v0.3-38, Ayan 2 Dec 16:56-17:05): "Open report" as soon as a report file exists (it is first
// written at the agent's answer), and "Stop Recording" while one is open (End investigation until v0.3-40; Ayan 3 Dec
// 15:36: the same red stop button and name as in the tool window's title bar). Both go to IntelliJ through adAction;
// never in a saved report or a replay.
function ijTools(st){if(!isIJ()||!M||!M.live||RPL.on)return '';var h='';
  if(M.hasReport)h+='<button class="ijb" onclick="return adCall(\'openReport\')" title="Opens the HTML report of this investigation in your browser">Open report</button>';
  if(!st.fin)h+='<button class="ijb end" onclick="return adCall(\'stopRecording\')" title="Stops this recording now and writes its report. The agent and the program are not stopped."><span class="sq"></span>Stop Recording</button>';
  return h;}
// IntelliJ (v0.3-40): the recorder stopped the recording (Stop Recording, or recording turned off), not the agent:
// its last step reads "Recording stopped (...)", so the end window and the diagram say "Recording stopped".
function recStopped(){return isIJ()&&!!D&&D.steps.some(function(s){return /^Recording stopped \(/.test(s.title);});}
// One line of Markdown (bold, italics, code), escaped first, for a summary line (v0.3-38: the end notice showed **...**).
function mdInline(x){return esc(x).replace(/`([^`]+)`/g,'<code>$1</code>').replace(/\*\*([^*]+)\*\*/g,'<b>$1</b>').replace(/\*([^*]+)\*/g,'<i>$1</i>');}
// Follow in Tabs on Timeline (v0.3-38, Ayan 2 Dec 21:06: "when the timeline is growing... it gradually follows it";
// in Tabs it did not): when a new Timeline row arrives and you were at the bottom of the page, the page scrolls down
// to it, like a chat. Scrolled up to read, it stays where you are until you come back to the bottom. Follow off: never.
// The older Follow (scroll to the current card when it changes) is for One page.
// 0.5.7 (Ayan, 19 Dec 2026 23:09: "initially it does not follow ... if I scroll down, then it starts working"): the
// page used to check "at the bottom" afresh before each draw and moved only for new rows. So the first draw never moved
// (a Timeline already taller than the window stayed at the top), and a draw that made the page taller without a new
// row (values under a pause, a longer message, rows wrapping in a narrow tool window) left it more than 120 px above
// the bottom; from then on nothing followed until you scrolled down yourself. Now each followed part remembers whether
// it is following: it starts following, keeps the newest entry in view after every draw, and stops only when you
// scroll away; back at the end, it follows again. Our own smooth scroll is never taken for yours.
// Where (Ayan, 19 Dec 23:25-23:31): Tabs, Timeline ('tl'); Tabs, Communication and Call Log ('ad') only when the
// window is wide enough (1100 px, the same width at which the diagram sits beside the log and stays in view; narrower,
// the diagram is above the log and following would push it out); One page, the Timeline only ('op'), while the
// investigation runs (when it ends, the page goes to the Conclusion as before). An investigation that had already
// finished when the page opened is not followed.
var TLS={stick:{tl:true,ad:true,op:true},run:false,anim:0,y:0};
function tlPart(){if(!(M&&M.live&&!RPL.on&&follow))return '';
  if(!avOn)return D&&D.finish==null?'op':'';
  return avTab==='tl'?'tl':avTab==='ad'&&window.innerWidth>=1100?'ad':'';}
function tlOpEnd(){var b=document.getElementById('p2b');return b&&b.getClientRects().length?b.getBoundingClientRect().bottom:null;}
function tlAtEnd(part){if(part!=='op'){var d=document.documentElement;return d.scrollHeight-window.innerHeight-window.scrollY<=2;}
  var e=tlOpEnd();return e==null||e<=window.innerHeight;}
function tlNearEnd(part){if(part!=='op')return atBottom();
  var e=tlOpEnd(),t=document.getElementById('top');return e!=null&&e>=(t?t.getBoundingClientRect().bottom:0)&&e<=window.innerHeight+120;}
window.addEventListener('scroll',function(){var y=window.scrollY,part=tlPart();
  if(part){if(tlNearEnd(part))TLS.stick[part]=true;
    else if(!(TLS.anim&&Date.now()-TLS.anim<1500&&y>TLS.y-40)&&!(part!=='op'&&y>=TLS.y-1))TLS.stick[part]=false;}   // you left the end
  TLS.y=y;});
['wheel','keydown','touchmove','mousedown'].forEach(function(ev){window.addEventListener(ev,function(){TLS.anim=0;},{passive:true});});   // you scroll: it counts
// The page's own jumps (a tab change, the switch to One page) are not yours: tlOwn(y) before them (0.5.7, BR-55: the
// switch to One page scrolls to the top, which was taken for you scrolling up and ended the Timeline's follow at once).
function tlOwn(y){TLS.anim=Date.now();TLS.y=y;}
function tlFollow(){var part=tlPart();if(!part||!TLS.run||!TLS.stick[part]||tlAtEnd(part))return;
  var top=part==='op'?window.scrollY+tlOpEnd()-window.innerHeight+8:document.documentElement.scrollHeight;
  TLS.anim=Date.now();TLS.y=window.scrollY;window.scrollTo({top:top,behavior:'smooth'});}
function atBottom(){var d=document.documentElement;return window.innerHeight+window.scrollY>=d.scrollHeight-120;}
// PERF-2 (Ayan, 9 Dec 16:13; docs/testing/performance.md). Measured on a 2-core machine: the page took a third of the
// machine during a live run, most of it in rebuilding and restyling the whole page every second. Each part can be
// switched off with a registry key, which reaches the page as window.AD_PERF (the IntelliJ live view only):
//   a    redraw only when something changed: the 1 s tick updates the clock and redraws fully every 5 s at most;
//        a part whose HTML is the same as last time is not written again
//   b    in Tabs, build only the tab you see; the others are built when you open them
//   calm looping animations stop after 3 cycles (the live chip keeps blinking); they play again when the part changes
//   hid  the view paused while it is not showing (IntelliJ tells the page: adShown)
// Only while live: a report is drawn once and when you click, and stays exactly as before.
function pf(k){var o=window.AD_PERF;return !!(M&&M.live)&&(!o||o[k]!==false);}
var adHidden=false,PT={key:-1,at:0};
function avHid(t){return pf('b')&&avOn&&avTab!==t;}
function setH(el,h,x){if(!el)return false;var k=h+'\u0001'+(x||'');if(pf('a')&&el.__h===k)return false;el.innerHTML=h;el.__h=k;return true;}
function rootVar(n,v){var d=document.documentElement.style;if(pf('a')&&d.getPropertyValue(n)===v)return;d.setProperty(n,v);}
function perfKey(T){var n=0;(D?D.steps:[]).forEach(function(s){if(s.start<=T)n++;if(s.end!=null&&s.end<=T)n++;});return n;}
function adShown(v){if(!pf('hid'))return;adHidden=!v;document.body.classList.toggle('adhid',!v);if(v&&D&&window.__T!==undefined)draw(M&&M.live&&D.finish==null&&!RPL.on?nowT():window.__T);}
function draw(T){
  window.__T=T;document.body.classList.toggle('calm',pf('calm'));if(D){PT.key=perfKey(T);PT.at=Date.now();}
  if(!D){if(isIJ()){var ab0=document.getElementById('avbar');if(ab0)ab0.remove();}   // REC-232: no tabs (or their counts) of a cleared investigation
    document.getElementById('top').innerHTML='<div class="nowbar now work" style="--kc:'+(clearedId?CHIPC.READY:'#64748b')+'"><span class="chip">'+(clearedId?'READY':'WAITING')+'</span><span class="what">'+(clearedId?'Ready for the next investigation':'No active investigation')+'</span><span class="tools"><span id="toast"></span>'+(clearedId?'<button onclick="return showLast()" title="Show the investigation that was cleared">Show the last one again</button>':'')+'<button onclick="return theme()">'+(document.body.classList.contains('light')?'Dark':'Light')+'</button></span></div>';var a0=document.getElementById('app');if(a0)a0.innerHTML='';return;}
  // PERF-2 a: a change on the page's root restyles all of it (8 ms on a 5,000-element page), so the animations' phase is
  // not moved on every draw, and the root's sizes are only set when they changed (rootVar)
  // PERF-2 b: a new recording opens in Tabs (avBar, REC-187) before its parts are built, so the hidden tabs never are
  if(pf('b')&&!avChosen&&isIJ()&&!avOn){avOn=true;avOpen();document.body.classList.add('av');AV_TABS.forEach(function(t){document.body.classList.toggle('av-'+t[0],avTab===t[0]);});}
  if(!pf('a')){var _t=performance.now();document.documentElement.style.setProperty('--ph16',(-(_t%1600))+'ms');document.documentElement.style.setProperty('--ph30',(-(_t%3000))+'ms');}
  var open={};document.querySelectorAll('details[data-k]').forEach(function(d){open[d.getAttribute('data-k')]=d.open;});
  var _ls=document.getElementById('logsc'),_lt=_ls?_ls.scrollTop:0,_lf=_ls?_ls.scrollTop+_ls.clientHeight>=_ls.scrollHeight-30:true;
  var st=state(T),n=nowLine(st);window.__st=st;
  var tp=document.getElementById('top');if(!document.getElementById('nowh')){tp.innerHTML='<div id="nowh"></div><div id="scrub"></div>';}
  document.getElementById('nowh').innerHTML='<div class="nowbar now '+n.c+(n.what?'':' bare')+'"'+(CHIPC[n.chip]?' style="--kc:'+CHIPC[n.chip]+'"':'')+'><span class="chip'+(n.live?' live':'')+'">'+((n.c!=='done'||n.live)&&!n.still?'<span class="ldot" style="--d:var(--onc)"></span>':'')+(RPL.on?'REPLAY &#183; ':'')+esc(n.label||n.chip)+'</span>'+kindChip(T)+mcpChips()+edChip(T)+'<span class="what" title="'+esc(n.what+' '+n.why)+'">'+esc(n.what)+(n.why?' <span class="why2">&#183; '+esc(n.why)+'</span>':'')+'</span><span class="tm">'+clk(Math.max(0,T))+'</span>'
    +'<span class="tools">'+(st.fin||RPL.on||!M.live||isIJ()?'':'<button class="term" onclick="return stopInv()" title="Stops the agent\'s program, removes the agent\'s breakpoints and ends the investigation. Your own breakpoints and launches are left alone.">&#9632; Stop investigation &amp; clean up</button>')+'<span id="toast"></span>'+ijTools(st)+p1Controls(st)+(M.live&&D.finish!=null?(M.hasReport&&!isIJ()?'<button onclick="return adCall(\'openReport\')" title="Open the HTML report of this investigation">Open report</button>':'')+'<button onclick="return clearView()" title="Empty this view until the next investigation starts; the report and the history are not affected">Clear</button>':'')+(M.live?'<label><input type="checkbox" '+(follow?'checked':'')+' onchange="follow=this.checked"> Follow</label>':'')+'<button onclick="return theme()">'+(document.body.classList.contains('light')?'Dark':'Light')+'</button></span></div>';
  var rl=refList();if(rl)document.getElementById('nowh').insertAdjacentHTML('beforeend',rl);
  if(n.rows)document.getElementById('nowh').insertAdjacentHTML('beforeend','<div class="lrows">'+n.rows.map(function(r){return '<span class="lk">'+esc(r[0])+'</span><span class="lv">'+esc(r[1])+'</span>';}).join('')+'</div>');
  var c=card(st),app=document.getElementById('app');
  if(!document.getElementById('hd')){app.innerHTML='<div class="cl2"><div class="lcol"><div id="hd"></div><section class="part" id="dbg"><div class="phd" title="Click to fold or open. Click a step for its details; its N calls button shows or hides its calls" onclick="tlFolded=!tlFolded;draw(window.__T)"><span class="fold">&#9662;</span><b>Timeline</b><span class="secsub">what the agent asked and what the program did, step by step</span><span class="secsub tln" id="tln"></span><span class="tog" id="tlm"></span></div><div id="tlf" class="tlf"></div><div id="p2b"></div></section></div><div class="rcol"><section class="part" id="cv"></section><section class="part" id="ov"></section><div id="cc"></div><section class="part" id="rs"><div class="phd" id="rsh" onclick="rsFolded=!rsFolded;draw(window.__T)"></div><div id="seqbox"></div></section><section class="part" id="ad"><div class="phd" onclick="p1Folded=!p1Folded;draw(window.__T)"><span class="fold">&#9662;</span><b>Agent and debugger</b><span class="secsub">click to fold</span><span id="p1sum" class="p1sum"></span></div><div class="p1b"><div class="p1l">'+stageHTML()+'</div><div class="p1r"><div class="rh" title="Click to fold or open" onclick="lgFolded=!lgFolded;draw(window.__T)"><span class="fold">&#9662;</span><b>Call Log</b><span id="p1n" class="n"></span><button id="lgx" class="tcx" onclick="event.stopPropagation();lgAll=!lgAll;draw(window.__T);return false;"></button></div><div id="p1log"></div></div></div></section></div></div>';}
  setH(document.getElementById('hd'),headHTML());
  // 1 Dec 11:07 (Ayan): left = prompt, Agent details, Timeline; right = the Conclusion on top once it is there
  setH(document.getElementById('cc'),c.fin||'');
  var ovE=document.getElementById('ov'),cvE=document.getElementById('cv');if(ovE){if(!avHid('ov'))setH(ovE,ovHTML(st));ovE.classList.toggle('folded',ovFolded);}if(cvE){if(!avHid('cv'))setH(cvE,cvHTML(st));cvE.classList.toggle('folded',cvFolded&&!avOn);}
  // part 1
  var lg=calllog(st,c.det),R=rows(st);
  document.getElementById('ad').classList.toggle('folded',p1Folded);
  var P=parts(st);document.getElementById('p1sum').textContent=p1Folded?('Agent: '+P.agent[0]+' · Plugin: '+P.plugin[0]+' · VM: '+P.vm[0]+(R.length?' · last: '+R[R.length-1].kl+' '+R[R.length-1].m:'')):'';
  if(!avHid('ad'))setH(document.getElementById('p1log'),lg.h.replace(/onclick="openD\('(r[a-z]+\d+)'\)"/g,function(m,k){var r=R.filter(function(x){return 'r'+x.k+Math.round(x.at)===k;})[0];return 'onclick="return rowClick(\''+k+'\','+(r?r.si:-1)+')"';}));
  document.getElementById('p1n').textContent=R.length+' entries';
  // part 2
  var tog='<span class="tog"><button class="'+(pathMode==='pauses'?'on':'')+'" onclick="event.stopPropagation();return setMode(\'pauses\')">Pauses</button><button class="'+(pathMode==='call'?'on':'')+'" onclick="event.stopPropagation();return setMode(\'call\')">Call path</button></span>';
  document.getElementById('rs').classList.toggle('folded',rsFolded);
  document.getElementById('rsh').innerHTML='<span class="fold">&#9662;</span><b>Runtime Sequence</b><span class="secsub">'+(pathMode==='call'?'how the program got to each pause':isIJ()&&lpItems(st)?'where the program paused or logged, in order':'where the program paused, in order')+' &#183; click a box</span>'+(rsFolded?'':tog);
  document.getElementById('dbg').classList.toggle('folded',tlFolded);var _p1r=document.querySelector('#ad .p1r');if(_p1r)_p1r.classList.toggle('lgfold',lgFolded);
  document.getElementById('tln').textContent=st.seen.length?st.seen.length+' call'+(st.seen.length>1?'s':''):'';
  document.getElementById('tlm').innerHTML='<button class="'+(tlMode==='step'?'on':'')+'" onclick="event.stopPropagation();return setTl(\'step\')" title="The calls inside the step they were made in">By step</button><button class="'+(tlMode==='all'?'on':'')+'" onclick="event.stopPropagation();return setTl(\'all\')" title="All calls in one list, in order">All calls</button>';
  if(!avHid('tl')){tlfDraw(st);setH(document.getElementById('p2b'),'<div class="flowcol" id="tcb">'+(tlMode==='all'?calls(st):timeline(st,c))+'</div>',hlKey);}scrubBar(st);
  if(!avHid('rs'))setH(document.getElementById('seqbox'),'<div class="mapcol">'+(pathMode==='call'?callMap(st):map(st))+'</div>',hlKey);
  document.querySelectorAll('details[data-k]').forEach(function(d){var k=d.getAttribute('data-k');if(open[k])d.open=true;});
  var _nl=document.getElementById('logsc');if(_nl){if(RPL.on){var cr=(follow||M.live)&&_nl.querySelector('li.cur');if(cr)_nl.scrollTop=cr.offsetTop-_nl.clientHeight/2;else _nl.scrollTop=_lt;}else _nl.scrollTop=(follow&&_lf)?_nl.scrollHeight:_lt;}
  if(hlKey){var hb=document.getElementById(hlKey);if(hb)hb.classList.add('hl');}
  rootVar('--toph',(document.getElementById('top').offsetHeight+6)+'px');
  window.__det=c.det;sheet();
  document.querySelectorAll('.blk').forEach(function(b){b.classList.toggle('open',b.id===openId);});
  var _hadd=avHid('ad'),_pl=_hadd?null:document.querySelector('#ad .p1l');if(_pl)rootVar('--diagh',Math.max(220,_pl.offsetHeight)+'px');
  // PERF-2 b: the diagram's state is kept even when its tab is hidden (small; BR-14)
  updStage(st,R);msgFit();if(window.requestAnimationFrame)requestAnimationFrame(function(){try{msgFit();}catch(x){}});
  if(M.live&&follow&&!RPL.on&&c.key!==lastKey&&window.innerWidth>=760&&(avOn||c.key==='fin')){   // 0.5.7: in One page the Timeline's follow (tlFollow) replaces the card follow while it runs
    if(c.key==='fin'&&lastKey===null)window.scrollTo(0,0);   // opened on a finished investigation: start at the top
    else{var fe=document.getElementById(c.key);if(fe)fe.scrollIntoView({block:c.key==='fin'?'start':'nearest',behavior:'smooth'});}}
  lastKey=c.key;
  if(!avHid('tl'))tcFit();if(!_hadd)lgFit();avBar();
  if(D&&D.finish==null)TLS.run=true;   // 0.5.7: this page saw the investigation running
  tlFollow();
}
// 1 Dec 10:58 (Ayan: no small scroll bars): the diagram is no longer sized to the window; it takes the height it needs.
function fitAd(){var e=document.getElementById('ad');if(!e)return;if(true){e.style.maxHeight='';e.style.height='';return;}
  var top=Math.max(e.getBoundingClientRect().top,document.getElementById('top').getBoundingClientRect().bottom+4);var h=Math.max(260,window.innerHeight-top-8);e.style.height=h+'px';e.style.maxHeight=h+'px';}
window.addEventListener('scroll',fitAd);
window.addEventListener('resize',function(){lastRowKey=null;if(window.__T!==undefined)draw(window.__T);
  if(D&&D.finish!=null&&!userScrolled&&lastKey==='fin')window.scrollTo(0,0);});
var userScrolled=false;['wheel','keydown','touchmove','mousedown'].forEach(function(ev){window.addEventListener(ev,function(e){if(ev!=='mousedown'||e.clientX>=document.documentElement.clientWidth)userScrolled=true;},{passive:true});});
var openId=null;
function openD(id){openId=openId===id?null:id;sheet();if(window.__T!==undefined)draw(window.__T);document.querySelectorAll('.blk').forEach(function(b){b.classList.toggle('open',b.id===openId);});return false;}
var popArea='flow';
document.addEventListener('click',function(e){var a=e.target.closest('[onclick*="openD("],[onclick*="rowClick("]');if(a)popArea=a.closest('.mapcol')?'map':'flow';},true);
document.addEventListener('click',function(e){if(!openId)return;if(e.target.closest('#pop')||e.target.closest('[onclick*="openD("],[onclick*="rowClick("]')||e.target.closest('.rpbar'))return;openD(null);});
function anchorEl(){if(!openId)return null;
  if(popArea==='map'){var m=document.querySelector('.mapcol [data-o="'+openId+'"],#p1log [data-o="'+openId+'"]');if(m)return m;}
  return document.getElementById(openId)||document.querySelector('[data-o="'+openId+'"]');}
function sheet(){var e=document.getElementById('pop'),d=openId&&window.__det&&window.__det[openId];
  if(!d){e.classList.remove('on');e.innerHTML='';return;}
  var o={};e.querySelectorAll('details[data-k]').forEach(function(x){o[x.getAttribute('data-k')]=x.open;});var sc=e.querySelector('.pb')?e.querySelector('.pb').scrollTop:0;
  e.innerHTML='<div class="ph" title="Drag to move · double-click to put it back next to the item"><span class="grip">&#10303;</span><b>'+d.t+'</b>'+(PU.x!==null||PU.w?'<button class="x" onclick="popReset();return false;" title="Put it back next to the item, at its normal size">&#8634;</button>':'')+'<button class="x" onclick="openD(null)" title="Close (Esc)">&#10005;</button></div><div class="pb">'+d.h+'</div><div class="rz" title="Drag to resize"></div>';e.classList.add('on');
  e.querySelectorAll('details[data-k]').forEach(function(x){if(o[x.getAttribute('data-k')])x.open=true;});e.querySelector('.pb').scrollTop=sc;
  place();}
var PU={x:null,y:null,w:null,h:null};
function place(){var e=document.getElementById('pop');if(!e.classList.contains('on'))return;
  var vw=window.innerWidth,vh=window.innerHeight,avb=document.getElementById('avbar'),
    // REC-224: below the tab bar too when the tabs show (it is fixed under #top), so a popup's title is not hidden
    top0=Math.max(document.getElementById('top').getBoundingClientRect().bottom,avb&&avb.getBoundingClientRect().height>0?avb.getBoundingClientRect().bottom:0)+8;
  var w=PU.w||Math.min(600,vw-24);e.style.width=Math.min(w,vw-16)+'px';
  if(PU.h){e.style.height=Math.min(PU.h,vh-16)+'px';e.style.maxHeight='none';}else{e.style.height='';e.style.maxHeight='';}
  if(PU.x!==null){e.dataset.side='none';var ww=e.offsetWidth,hh=e.offsetHeight;e.style.left=Math.max(4,Math.min(PU.x,vw-ww-4))+'px';e.style.top=Math.max(4,Math.min(PU.y,vh-hh-4))+'px';return;}
  var h=e.offsetHeight,a=anchorEl(),x,y;
  if(a){var r=a.getBoundingClientRect();
    if(r.right+14+w<=vw-8){x=r.right+14;e.dataset.side='left';}
    else if(r.left-14-w>=8){x=r.left-14-w;e.dataset.side='right';}
    else{x=Math.max(8,Math.min(vw-w-8,r.left));e.dataset.side='top';}
    y=e.dataset.side==='top'?r.bottom+8:r.top-16;
    if(e.dataset.side==='top'&&y+h>vh-8)y=Math.max(top0,r.top-h-8);
    y=Math.max(top0,Math.min(y,vh-h-8));
    var ay=Math.max(14,Math.min(h-14,r.top+r.height/2-y));e.style.setProperty('--ay',ay+'px');
    var ax=Math.max(14,Math.min(w-14,r.left+20-x));e.style.setProperty('--ax',ax+'px');}
  else{x=vw-w-12;y=top0;e.dataset.side='none';}
  e.style.left=x+'px';e.style.top=y+'px';}
function popReset(){PU={x:null,y:null,w:null,h:null};sheet();}
(function(){var drag=null,size=null,lastDown=0;
  document.addEventListener('mousedown',function(ev){var e=document.getElementById('pop');if(!e.classList.contains('on'))return;
    if(ev.target.closest('#pop .rz')){var r=e.getBoundingClientRect();size={x:ev.clientX,y:ev.clientY,w:r.width,h:r.height};if(PU.x===null){PU.x=r.left;PU.y=r.top;}ev.preventDefault();return;}
    var ph=ev.target.closest('#pop .ph');if(!ph||ev.target.closest('button'))return;
    var now=Date.now();if(now-lastDown<400){lastDown=0;popReset();ev.preventDefault();return;}lastDown=now;
    var r2=e.getBoundingClientRect();drag={dx:ev.clientX-r2.left,dy:ev.clientY-r2.top,moved:false};ev.preventDefault();});
  document.addEventListener('mousemove',function(ev){var e=document.getElementById('pop');
    if(size){PU.w=Math.max(300,Math.round(size.w+ev.clientX-size.x));PU.h=Math.max(140,Math.round(size.h+ev.clientY-size.y));
      e.style.width=PU.w+'px';e.style.height=PU.h+'px';e.style.maxHeight='none';return;}
    if(!drag)return;drag.moved=true;e.classList.add('dragging');PU.x=ev.clientX-drag.dx;PU.y=ev.clientY-drag.dy;e.dataset.side='none';e.style.left=PU.x+'px';e.style.top=PU.y+'px';});
  document.addEventListener('mouseup',function(){var e=document.getElementById('pop');
    if(size){size=null;sheet();return;}
    if(!drag)return;var m=drag.moved;drag=null;e.classList.remove('dragging');if(m)sheet();});
})();
window.addEventListener('resize',place);window.addEventListener('scroll',place,true);
document.addEventListener('keydown',function(ev){if(ev.key==='Escape'&&openId)openD(null);});
var RP={timer:null,scope:'pauses',speed:2500,key:null};
function rpKeys(){var d=window.__det||{};if(RP.scope==='pauses')return Object.keys(d).filter(function(k){return k==='prep'||/^p\d+$/.test(k)||k==='fin';});
  return Object.keys(d).filter(function(k){return /^s\d+$/.test(k);}).sort(function(a,b){return a.slice(1)-b.slice(1);});}
function rpGo(dlt){var k=rpKeys(),i=k.indexOf(openId);i=i<0?(dlt>0?0:k.length-1):Math.max(0,Math.min(k.length-1,i+dlt));RP.key=k[i];openId=k[i];draw(window.__T||0);
  var el=document.getElementById(k[i]);if(el)el.scrollIntoView({block:'nearest',behavior:'smooth'});return false;}
function rpStop(){if(RP.timer){clearInterval(RP.timer);RP.timer=null;}RP.key=null;}
function rpPlay(){if(RP.timer){rpStop();draw(window.__T||0);return false;}openId=null;rpGo(1);RP.timer=setInterval(function(){var k=rpKeys();if(k.indexOf(openId)>=k.length-1){rpStop();draw(window.__T||0);return;}rpGo(1);},RP.speed);draw(window.__T||0);return false;}
function replayBar(){var k=rpKeys(),i=k.indexOf(openId);
  return '<div class="rpbar"><button onclick="rpStop();return rpGo(-1)">&#8592; Previous</button><button onclick="rpStop();return rpGo(1)">Next &#8594;</button><button class="p" onclick="return rpPlay()">'+(RP.timer?'&#10073;&#10073; Pause':'&#8635; Replay')+'</button>'
   +'<select onchange="rpStop();RP.scope=this.value;openId=null;draw(window.__T||0)"><option value="pauses"'+(RP.scope==='pauses'?' selected':'')+'>Pauses</option><option value="all"'+(RP.scope==='all'?' selected':'')+'>All steps</option></select>'
   +'<select onchange="RP.speed=+this.value;if(RP.timer){rpStop();rpPlay();}"><option value="4000"'+(RP.speed===4000?' selected':'')+'>Slow</option><option value="2500"'+(RP.speed===2500?' selected':'')+'>Normal</option><option value="1200"'+(RP.speed===1200?' selected':'')+'>Fast</option></select>'
   +'<span class="rpn">'+(i<0?k.length+' '+(RP.scope==='pauses'?'stages':'steps'):(i+1)+' of '+k.length)+'</span><span class="hidden">replay of the finished investigation</span></div>';}

// ---------- call log (1 Dec 01:14, Ayan; mockup call-log-height-mockup.html): at most 440 px with its own scroll bar
// (the CSS, end of activity-app.css); draw() keeps it at the newest entry while the reader is at the bottom, where the
// reader scrolled to otherwise, and the current entry in view in a replay. "Show all" opens it to full length.
// (30 Nov 16:00 it was 220 px without a scroll bar: with the hop lines only 2 or 3 entries fitted.)
var lgAll=false;
function lgFit(){var box=document.querySelector('#ad .p1r'),sc=document.getElementById('logsc'),x=document.getElementById('lgx');if(!box||!sc)return;
  box.classList.toggle('lgall',lgAll);sc.style.removeProperty('max-height');
  var n=sc.querySelectorAll('li').length,need=lgAll||sc.scrollHeight>sc.clientHeight+4;
  if(x){x.style.display=need?'':'none';x.innerHTML=lgAll?'Show less &#9652;':'Show all '+n+' &#9662;';}}
// ---------- end notice (30 Nov): when the investigation ends while Agent Activity is open, the page blurs and a card
// says how it ended. Shown once per investigation; never for a report or for a run that had already ended.
// OK closes only the card (not the window).
var noticeSeenOpen={},noticeShown={};
function noticeWatch(m){if(!m||m.none||!m.id||!m.live)return;
  if(!m.finishedAt){noticeSeenOpen[m.id]=1;return;}
  if(noticeSeenOpen[m.id]&&!noticeShown[m.id]){noticeShown[m.id]=1;setTimeout(endNotice,350);}}
function cleanupText(){var out=[],ended=D.cleanup.some(function(c){return /^JVM ended: true/.test(c);}),launch='';
  D.cleanup.forEach(function(c){var m=c.match(/^Own launch: (.*)$/);if(m)launch=m[1];
    if(!/^(Action|Own launch|JVM ended|Termination|Finished by the MCP server|Ended by Eclipse)\b/.test(c))out.push(c);});
  if(ended)out.push((launch||D.title)+' ended');return out;}
// REC-113 (Ayan, 5 Dec 2026): the time spent waiting for you, as in the report (ActivityPage.waitingForYou): from the
// agent's message that ends its turn (answer, failed turn; not a permission request, which comes while its call is
// open) through the debugger's and the recorder's own steps, until any other step (your reply, the agent's next call).
function waitedForYou(upTo){var L=D.steps||[],w=false,t=0;
  L.forEach(function(s,k){if(upTo!=null&&k>upTo)return;if(w&&k>0&&L[k-1].end!=null){var g=s.start-L[k-1].end;if(g>0)t+=g;}
    var mg=msgOf(s),src=String(s.args&&s.args.Source||'');
    var pw=Number(s.args&&s.args.PermissionWaitMs)||0;if(pw>0)t+=pw;   // REC-134: a call's wait for your permission
    if(mg)w=mg.claude&&/waiting for you|turn failed$/.test(mg.kind);
    else if(!(/observed by/.test(src)||src==='Agent Debug Recorder'))w=false;});
  return t;}
// REC-131: the first step saying the agent answered ("When the agent (Claude) answered: ..."), or -1
// REC-132: a turn ended while the agent's background task ran ("... paused for its background task: ...") is not its
// answer; the last of those counts only when there is no answer (as ActivityPage.firstAnswer)
function firstAnswer(){var L=D.steps||[],b=-1;for(var k=0;k<L.length;k++){var t=L[k].title||'';if(/^When the .* answered: /.test(t))return k;
  if(/^When the .* paused for its background task: /.test(t))b=k;}return b;}
// fix3b (REC-131 in the drawn report, not only its no-script fallback): the debugging and the recording, with clock
// times; null before an answer (and for Eclipse recordings). Same figures as ActivityPage.debugged.
function hms(ms){return new Date(ms).toLocaleTimeString([],{hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false});}
function debugTimes(){var fa=firstAnswer();if(fa<0||!M||!M.startedAt)return null;
  var at=D.steps[fa].start,w=Math.min(waitedForYou(fa),at),ran=D.finish!=null&&M.finishedAt&&D.finish-at>=1000;
  return {took:dur(Math.floor((at-w)/1000)*1000),from:hms(M.startedAt),to:hms(M.startedAt+at),toShort:new Date(M.startedAt+at).toLocaleTimeString([],{hour:'2-digit',minute:'2-digit'}),
    rec:ran?dur(Math.floor(D.finish/1000)*1000):null,recTo:ran?hms(M.finishedAt):null};}
function debugLine(d){return 'Debugged in '+d.took+' ('+d.from+' \u2192 '+d.to+(d.rec?'; recording ran '+d.rec:'')+')';}
function endNotice(){if(!D||D.finish==null||!M||!M.live)return;var old=document.getElementById('endn');if(old)old.remove();
  var oc=D.outcome,a=an(),rc=a.rootCause||{},at=new Date(M.finishedAt).toLocaleTimeString([],{hour:'2-digit',minute:'2-digit'}),
    pauses=D.steps.filter(function(s){return s.kind==='STOP'&&s.cls;}).length,cl=cleanupText(),why=D.cleanup[0]||(isIJ()?String(D.conclusion||''):''),c,ic,title,sub,body,main;
  var ncalls=isIJ()?D.steps.filter(agentCall).length:D.steps.length;
  var waited=Math.min(waitedForYou(),D.finish),took=waited>=1000?D.finish-waited:D.finish;
  // REC-131 (Ayan, 6 Dec 2026): once the agent has answered, the debugging is from the start to its first answer (when
  // the report is first written); the recording's length in brackets (as ActivityPage.debugged in the report)
  var dt=debugTimes();if(dt)at=dt.toShort;   // fix3b: the agent finished at its answer, not when the recording ended
  var fa=firstAnswer(),first=fa<0?'':(function(){var at=D.steps[fa].start,w=Math.min(waitedForYou(fa),at);
    return '<div><b>'+dur(Math.floor((at-w)/1000)*1000)+'</b><span>debugging'+(D.finish-at>=1000?' (recording ran '+dur(Math.floor(D.finish/1000)*1000)+')':'')+'</span></div>';})();
  var stats='<div class="stats">'+(first||'<div><b>'+dur(took)+'</b><span>took'+(waited>=1000?' &#183; recording '+dur(D.finish):'')+'</span></div>')+'<div><b>'+ncalls+'</b><span>tool call'+(ncalls===1?'':'s')+'</span></div><div><b>'+pauses+'</b><span>pause'+(pauses===1?'':'s')+'</span></div></div>';
  var clean=cl.length?'<div class="cl"><div class="lbl">Cleaned up <span class="tag obs">OBSERVED</span></div><ul>'+cl.map(function(x){return '<li>'+esc(x.replace(/^Removed own breakpoint /,'breakpoint '))+'</li>';}).join('')+'</ul></div>':'';
  var rp=M.reportPath?String(M.reportPath):'',rn=rp.split(/[\/\\]/).pop();
  var rep=M.hasReport&&rp?'<div class="rep"><div class="f" title="'+esc(rp)+'">'+esc(rn)+'<small>HTML report of this investigation</small></div><button onclick="endClose();return adCall(\'openReport\')">Open</button><button onclick="return adCall(\'copyReportPath\')">Copy path</button></div>':'';
  if(!oc||oc==='FINISHED'){c='ok';ic='&#10003;';title='Investigation completed';sub=esc(D.title)+' &#183; the agent finished at '+at;
    if(rc.file){var cls=String(rc.file).split(/[\/\\]/).pop().replace(/\.java$/,''),ln=+(String(rc.lines||'').match(/\d+/)||[0])[0];
      body='<div class="rc"><div class="lbl">Root cause <span class="tag agent">FROM THE AGENT</span></div><a href="#" title="Open in the editor" onclick="return adGo(event,\''+esc(cls).replace(/'/g,'')+'\','+ln+')">'+esc(rc.file)+(rc.lines?' &#183; line'+(/-/.test(rc.lines)?'s ':' ')+esc(String(rc.lines).replace('-','\u2013')):'')+'</a>'+(a.title?'<div class="t">'+esc(a.title)+'</div>':'')+'</div>';}
    else body='<div class="why">'+mdInline(a.title||String(D.conclusion||'').split('\n').filter(function(l){return l.trim()&&!/^#/.test(l);})[0]||'The agent finished without naming a root cause.')+'</div>';
    main=['View conclusion','fin'];}
  else if(oc==='STOPPED'){c='stop';ic='&#9632;';title='Investigation stopped';sub='You stopped it at '+at;
    body='<div class="why">Stopped with <b>Stop investigation &amp; clean up</b>. The agent may still reply in its terminal, but nothing more happens in Eclipse.</div>';main=['View what was done',null];}
  else{c='end';ic='&#8856;';var stopped=recStopped();title=stopped?'Recording stopped':'Investigation ended';var closed=/closed the MCP connection/.test(why),down=/shutting down/.test(why),idle=oc==='EXPIRED';
    sub=(stopped?'You stopped the recording':closed?'The agent closed the connection':down?'The MCP server shut down':idle?'No call from the agent for a while':'Ended without the agent finishing it')+' &#183; '+at;
    body='<div class="why"><div class="lbl">Why</div>'+(closed?'The agent session ended before it finished (terminal closed, Ctrl+C or a new session).':down?'The agent&#39;s MCP server stopped before the agent finished.':idle?'The agent stopped calling, so Eclipse ended the investigation and cleaned up.':esc(why))+(isIJ()?'':' No conclusion.')+'</div>';
    main=['View what was done',null];}
  var e=document.createElement('div');e.id='endn';e.setAttribute('role','dialog');e.setAttribute('aria-modal','true');
  e.innerHTML='<div class="card '+c+'"><button class="x" title="Close this message" onclick="return endClose()">&#215;</button><div class="top"><div class="ic">'+ic+'</div><div><h2>'+title+'</h2><div class="sub">'+sub+'</div></div></div>'
    +'<div class="in">'+stats+body+clean+rep+'</div><div class="btns"><button class="okb" onclick="return endClose()">OK</button>'
    +'<button class="pri" onclick="return endClose('+(main[1]?'\''+main[1]+'\'':'null')+')">'+main[0]+'</button></div></div>';
  e.addEventListener('click',function(ev){if(ev.target===e)endClose();});document.body.appendChild(e);var p=e.querySelector('.pri');if(p)p.focus();}
function endClose(to){var e=document.getElementById('endn');if(e)e.remove();
  if(to==='fin'&&avOn)return avSet(null,'cc');
  if(to==='fin'){finOpen=true;draw(window.__T);var t=document.getElementById('fin');if(t)t.scrollIntoView({block:'start',behavior:'smooth'});}return false;}
document.addEventListener('keydown',function(ev){if(ev.key==='Escape')endClose();});
// ---------- All tool calls height (30 Nov): grows until its bottom reaches the bottom of the agent diagram (wide window;
// Debugging keeps at least 40 % of the left column) or half the window (small), then scrolls inside; "Show all" lifts the limit.
var tcAll=false,tcUser=false;
function tcFit(){var b=document.getElementById('tcb'),x=document.getElementById('tcx');if(!b||!x)return;   // 1 Dec: no own box any more
  var rows=b.querySelectorAll('tr').length,cap;
  if(window.innerWidth>=760){var s=document.querySelector('.rcol #ad .stage'),rc=document.querySelector('.rcol'),lc=document.querySelector('.lcol');
    var r=s&&s.offsetParent?s.getBoundingClientRect():null,top=b.getBoundingClientRect().top;
    cap=r?Math.round(r.bottom+(rc?rc.scrollTop:0)-top):360;if(lc)cap=Math.min(cap,Math.round((lc.getBoundingClientRect().bottom-top)*0.6));cap=Math.max(cap,160);}
  else cap=Math.max(200,Math.round(window.innerHeight*0.5));
  b.style.maxHeight='';var need=b.scrollHeight>cap+4;
  if(need&&!tcAll){b.style.maxHeight=cap+'px';b.style.overflowY='auto';}else{b.style.overflowY='';}
  if(x){x.style.display=need?'':'none';x.innerHTML=tcAll?'Show less &#9652;':'Show all '+rows+' &#9662;';}
  if(need&&!tcAll){var cur=b.querySelector('tr.cur');
    if(cur){var ct=cur.offsetTop,ch=cur.offsetHeight;if(ct<b.scrollTop||ct+ch>b.scrollTop+b.clientHeight)b.scrollTop=ct-b.clientHeight/2+ch/2;}
    else if(follow&&!tcUser)b.scrollTop=b.scrollHeight;}}
document.addEventListener('scroll',function(e){var b=document.getElementById('tcb');if(b&&e.target===b)tcUser=b.scrollTop+b.clientHeight<b.scrollHeight-8;},true);
window.addEventListener('resize',function(){tcFit();});
function theme(){var l=!document.body.classList.contains('light');document.body.classList.toggle('light',l);
  if(M&&M.live&&typeof window.adAction==='function'){try{window.adAction('theme',l?'light':'dark','');}catch(x){}}draw(RPL.on?window.__T:nowT());return false;}
// 1 Dec 2026: Eclipse's look changed (or the choice in its Preferences): the page follows, without loading again
function adLook(dark){document.body.classList.toggle('light',!dark);try{draw(RPL.on?window.__T:nowT());}catch(x){}}
function stopInv(){return adCall('stop');}
// live: the clock and the timers move every second until the investigation ends
setInterval(function(){if(PRESS.on&&!pressHeld())pressEnd();if(pressHeld())return;   // 0.5.6: no redraw under a press
  if(!(M&&M.live&&D&&D.finish==null&&!RPL.on&&!document.hidden)||adHidden)return;
  var T=nowT();if(!pf('a')||perfKey(T)!==PT.key||Date.now()-PT.at>=5000){draw(T);return;}
  window.__T=T;var tm=document.querySelector('#nowh .tm');if(tm)tm.textContent=clk(Math.max(0,T));},1000);   // PERF-2 a: the clock only

// ---------- Agent View tabs (1 Dec 2026, Ayan 16:30; mockup agent-view-tabs.html, first tried in Agent Debug Recorder
// for IntelliJ). "Tabs": one part of the page at a time, full width, like IntelliJ's Profiler; "One page": the page as
// before. Nothing is drawn twice: the tabs only choose which of the page's parts is shown (CSS classes on the body),
// and open that part if it was folded. The choice and the tab are remembered in this browser when it allows it.
// Ayan, 7 Dec 17:40: Agent details at the top of the Overview; Prompt, then Changes & validation, then Conclusion
// REC-187 (Ayan, 8 Dec 15:27-23:04): the Overview is the last tab, after the Conclusion, not the first
// 0.5.5 (Ayan, 19 Dec 2026): tab names in title case, as JetBrains' UI guidelines ask for tabs and buttons
var AV_TABS=[['tl','Timeline'],['ad','Communication and Call Log'],['rs','Runtime Sequence'],['pr','Prompt'],
  ['cv','Changes &amp; Validation'],['cc','Conclusion'],['ov','Overview'],['ag','Agent Details']];
// REC-154: Overview only for IntelliJ recordings; Changes & validation only once the agent changed code. REC-157 (Ayan,
// 7 Dec 17:10): in IntelliJ recordings Agent details is part of the Overview (under the stages), not a tab of its own.
function avShown(t){if(t==='ov')return isIJ();
  if(t==='cv')return !!(isIJ()&&D&&D.steps);   // REC-295: always, also without a change
  if(t==='ag')return !isIJ();return true;}
var avOn=false,avTab='tl',ovFolded=true,cvFolded=true;   // REC-187: the Overview starts folded   // REC-175: the Overview folds; Changes & validation starts folded in One page  // One page is the default; Tabs is the second view
// Agent Debug Recorder for IntelliJ (Ayan, 1 Dec 21:35; report/ORIGIN.md): a recording made by watching IntelliJ
// (mode RECORDED) opens in Tabs until you choose a view yourself. avChosen: a view was chosen for this investigation.
// Nothing is remembered between pages or investigations (Ayan, 2 Dec 13:57, v0.3-36): each one opens in Tabs on
// Timeline, so a new run never starts on an empty Conclusion. Until v0.3-35 the view and tab were kept in localStorage.
var avChosen=false;
function avOpen(){if(!avOn)return;
  if(avTab==='rs')rsFolded=false;if(avTab==='ad'){p1Folded=false;lgFolded=false;}if(avTab==='ag'||avTab==='ov')agFolded=false;if(avTab==='ov')ovFolded=false;/* REC-187: its own tab shows it open */
  if(avTab==='pr')promptAll=true;if(avTab==='cc')finOpen=true;if(avTab==='tl')tlFolded=false;}
// Each tab keeps its place while the page is open (v0.3-39a, Ayan 3 Dec 11:23: back on Timeline it started at the top).
// Live with Follow on, Timeline comes back at the newest row if you left it at the bottom (or never scrolled it); a
// tab you left while reading, Follow off, a finished investigation or a report come back where you left them. Nothing
// is stored: a new page or a new investigation starts fresh (BR-16).
var avPos={},avBottom={};
function avRestore(){var t=avTab,d=document.documentElement;
  if((t==='tl'||t==='ad'&&window.innerWidth>=1100)&&M&&M.live&&follow&&!RPL.on&&(avPos[t]===undefined||avBottom[t])){
    tlOwn(window.scrollY);window.scrollTo(0,d.scrollHeight);requestAnimationFrame(function(){tlOwn(window.scrollY);window.scrollTo(0,d.scrollHeight);});}
  else{var y=avPos[t]||0;tlOwn(y);window.scrollTo(0,y);requestAnimationFrame(function(){tlOwn(y);window.scrollTo(0,y);});}}
function avSet(view,tab){if(avOn){avPos[avTab]=window.scrollY;avBottom[avTab]=atBottom();}
  if(view){avOn=view==='tabs';avChosen=true;}if(tab)avTab=tab;
  // a message still flying was placed for the old layout: stop it, the next one is placed for the new layout
  document.querySelectorAll('.stage .pk').forEach(function(p){try{p.getAnimations().forEach(function(x){x.cancel();});}catch(x){}
    p.style.opacity='0';});
  // Agent Debug Recorder for IntelliJ (Ayan, 1 Dec 16:34; report/ORIGIN.md): the part to show is chosen before the page
  // draws, so the diagram and its message are measured where they are shown (the arrow was cut short otherwise).
  document.body.classList.toggle('av',avOn);AV_TABS.forEach(function(t){document.body.classList.toggle('av-'+t[0],avOn&&avTab===t[0]);});
  avOpen();draw(window.__T);if(avOn)avRestore();else{tlOwn(0);window.scrollTo(0,0);tlFollow();}return false;}   // 0.5.7: One page live lands at the Timeline's newest row
function avBar(){var top=document.getElementById('top');if(!top)return;
  if(!avChosen&&isIJ()&&!avOn){avOn=true;avOpen();}/* REC-187: Tabs opens on the Timeline */var b=document.getElementById('avbar');
  if(!b){b=document.createElement('nav');b.id='avbar';top.parentNode.insertBefore(b,top.nextSibling);}
  rootVar('--avtop',top.offsetHeight+'px');
  var n={tl:D?D.steps.length:0};
  setH(b,'<div class="avtabs">'+(avOn?AV_TABS.filter(function(t){return avShown(t[0]);}).map(function(t){return '<button class="avt'+(t[0]===avTab?' on':'')
      +'" onclick="return avSet(null,\''+t[0]+'\')">'+t[1]+(n[t[0]]?'<span class="avn">'+n[t[0]]+'</span>':'')+'</button>';}).join('')
      :'<span class="avlbl">One Page</span>')+'</div>'
    +'<div class="avsw" title="How the investigation is shown"><button class="'+(avOn?'on':'')+'" onclick="return avSet(\'tabs\')">Tabs</button>'
    +'<button class="'+(avOn?'':'on')+'" onclick="return avSet(\'page\')">One Page</button></div>');   // 0.5.5: Tabs first
  document.body.classList.toggle('av',avOn);
  AV_TABS.forEach(function(t){document.body.classList.toggle('av-'+t[0],avOn&&avTab===t[0]);});}
avOpen();
// start: after the tab code above, so draw() finds AV_TABS
// PERF-1 (Ayan, 9 Dec 14:37-14:42): a fixed workload to measure the page's cost, before and after a change.
// Ctrl+Shift+L opens a small panel: pick a report file (.html), and its recording plays here as if live, at 1x, 2x or 4x:
// the steps arrive in their recorded order and spacing, sent once a second like IntelliJ's live view does. At the end
// the panel shows how often the page drew itself and how long that took, measured in this browser. Nothing is recorded.
var SIM={on:false,timer:null,n:0,sum:0,max:0,slow:0,times:[]};
function simPanel(){var p=document.getElementById('simp');if(p){p.remove();return;}
  p=document.createElement('div');p.id='simp';
  p.style.cssText='position:fixed;right:14px;bottom:14px;z-index:99999;background:#111827;color:#e5e7eb;border:1px solid #4b5563;border-radius:8px;padding:10px 12px;font:12.5px system-ui,sans-serif;max-width:430px;box-shadow:0 4px 18px rgba(0,0,0,.4)';
  p.innerHTML='<b>Simulate a live run</b> <span style="opacity:.7">(measurement)</span><div style="margin:8px 0"><input id="simf" type="file" accept=".html,.htm"></div>'
    +'<div>Speed <select id="simx"><option value="1">1x</option><option value="2" selected>2x</option><option value="4">4x</option></select> '
    +'<button id="simgo">Start</button> <button id="simx2">Close</button></div><div id="simr" style="margin-top:8px;white-space:pre-wrap"></div>';
  document.body.appendChild(p);
  document.getElementById('simx2').onclick=function(){simStop();p.remove();};
  document.getElementById('simgo').onclick=function(){var f=document.getElementById('simf').files[0];if(!f){simSay('Pick a report file first.');return;}
    var r=new FileReader();r.onload=function(){try{simStart(simModel(String(r.result)),+document.getElementById('simx').value);}catch(e){simSay('Not a report of this tool: '+e.message);}};r.readAsText(f);};}
function simSay(t){var r=document.getElementById('simr');if(r)r.textContent=t;}
function simModel(html){var i=html.indexOf('window.AD_MODEL');if(i<0)throw new Error('no recording in it');var j=html.indexOf('{',i),d=0,q=false,e=false,k=j;
  for(;k<html.length;k++){var c=html[k];if(q){if(e)e=false;else if(c==='\\')e=true;else if(c==='"')q=false;continue;}if(c==='"')q=true;else if(c==='{')d++;else if(c==='}'){d--;if(!d)break;}}
  return JSON.parse(html.slice(j,k+1));}
function simStop(){if(SIM.timer)clearInterval(SIM.timer);SIM.timer=null;SIM.on=false;}
function simStart(o,x){simStop();var t0=o.startedAt,now=Date.now(),sh=function(t){return t==null?t:now+Math.round((t-t0)/x);};
  var steps=(o.steps||[]).map(function(s){var c=JSON.parse(JSON.stringify(s));c.start=sh(s.start);c.end=sh(s.end);return c;});
  var base=JSON.parse(JSON.stringify(o));base.id=String(o.id)+'-sim'+now;base.live=true;base.startedAt=now;base.steps=[];base.finishedAt=null;base.outcome=null;
  base.conclusion=null;base.hasReport=false;base.cleanup=[];
  var fin=JSON.parse(JSON.stringify(base));fin.steps=steps;fin.finishedAt=sh(o.finishedAt);fin.outcome=o.outcome;fin.conclusion=o.conclusion;fin.cleanup=o.cleanup;
  SIM={on:true,timer:null,n:0,sum:0,max:0,slow:0,times:[],sent:-1,began:now};
  if(!window.__simDraw){window.__simDraw=draw;draw=function(T){var a=performance.now();window.__simDraw(T);var d=performance.now()-a;
    if(SIM.on){SIM.n++;SIM.sum+=d;SIM.max=Math.max(SIM.max,d);if(d>50)SIM.slow++;SIM.times.push(d);}};}
  simSay('Running at '+x+'x: '+steps.length+' steps, about '+dur((o.finishedAt-t0)/x)+'.');
  SIM.timer=setInterval(function(){var t=Date.now(),k=0;while(k<steps.length&&steps[k].start<=t)k++;
    if(fin.finishedAt!=null&&t>=fin.finishedAt){adUpdate(fin);simDone(steps.length);return;}
    if(k!==SIM.sent){SIM.sent=k;var m=JSON.parse(JSON.stringify(base));m.steps=steps.slice(0,k);adUpdate(m);}},1000);}
function simDone(n){simStop();var ts=SIM.times.slice().sort(function(a,b){return a-b;}),p95=ts.length?ts[Math.min(ts.length-1,Math.floor(ts.length*.95))]:0;
  window.__simStats={steps:n,draws:SIM.n,avg:SIM.n?SIM.sum/SIM.n:0,p95:p95,max:SIM.max,over50:SIM.slow,seconds:(Date.now()-SIM.began)/1000};var r=window.__simStats;
  simSay('Done: '+n+' steps in '+dur(r.seconds*1000)+'.\n'+r.draws+' draws, average '+Math.round(r.avg)+' ms, 95% under '+Math.round(r.p95)+' ms, slowest '+Math.round(r.max)+' ms, '+r.over50+' over 50 ms.');
  try{console.log('[PERF-1] '+JSON.stringify(r));}catch(x){}}
document.addEventListener('keydown',function(ev){if(ev.ctrlKey&&ev.shiftKey&&(ev.key==='L'||ev.key==='l')){ev.preventDefault();simPanel();}});
// PERF-3 (Ayan, 9 Dec 18:18): the live view reports on itself, so a slow machine can be checked in any installed version.
// Every redraw of a live page is timed (performance.now around draw: nothing else is done). Once a minute while a
// recording runs, one line goes to IntelliJ's log (idea.log) through adAction('perfLog'); "Live View Performance" in the
// tool window's menu asks the page (adPerfShow), which hands the numbers to IntelliJ ('perfShow') for a notification.
// A report page counts nothing.
var LVS={id:null};
function lvsReset(id){LVS={id:id,since:Date.now(),n:0,sum:0,max:0,slow:0,pn:0,psum:0,pmax:0,pslow:0,pfrom:Date.now()};}
function lvsAdd(d){if(!(M&&M.live&&M.id))return;if(LVS.id!==M.id)lvsReset(M.id);
  LVS.n++;LVS.sum+=d;LVS.max=Math.max(LVS.max,d);if(d>50)LVS.slow++;LVS.pn++;LVS.psum+=d;LVS.pmax=Math.max(LVS.pmax,d);if(d>50)LVS.pslow++;}
(function(){var f=draw;draw=function(T){var a=performance.now();f(T);lvsAdd(performance.now()-a);};})();
function lvsPart(n,sum,max,slow,ms){return n+' redraw'+(n===1?'':'s')+(n?', average '+Math.round(sum/n)+' ms, slowest '+Math.round(max)+' ms, '+slow+' over 50 ms':'')
  +(ms>0?', page busy '+(Math.round(sum/ms*1000)/10)+'% of the time':'');}
function lvsFlags(){return 'redraw on change '+(pf('a')?'on':'off')+', visible tab only '+(pf('b')?'on':'off')+', still '+(pf('calm')?'on':'off')+', pause when hidden '+(pf('hid')?'on':'off');}
function lvsText(){if(!LVS.id||!(M&&M.live&&LVS.id===M.id))return 'Nothing measured yet: the numbers start with a recording shown live in this view.';
  var now=Date.now();return 'This recording ('+dur(now-LVS.since)+'): '+lvsPart(LVS.n,LVS.sum,LVS.max,LVS.slow,now-LVS.since)+'.\n'
    +'Last minute or less: '+lvsPart(LVS.pn,LVS.psum,LVS.pmax,LVS.pslow,now-LVS.pfrom)+'.\n'
    +'View '+(adHidden?'hidden':'showing')+'; '+lvsFlags()+'.';}
// Live View Performance (C, Ayan 19:03): the numbers go to IntelliJ, which shows them as a notification outside the page
function adPerfShow(){if(typeof window.adAction==='function')try{window.adAction('perfShow',lvsText(),'');}catch(x){}return false;}
function lvsLog(){if(!(M&&M.live&&D&&D.finish==null)||LVS.id!==M.id||typeof window.adAction!=='function')return;
  var now=Date.now(),line='live view: last '+dur(now-LVS.pfrom)+': '+lvsPart(LVS.pn,LVS.psum,LVS.pmax,LVS.pslow,now-LVS.pfrom)
    +'; this recording ('+dur(now-LVS.since)+'): '+lvsPart(LVS.n,LVS.sum,LVS.max,LVS.slow,now-LVS.since)+'; view '+(adHidden?'hidden':'showing')+'; '+lvsFlags();
  LVS.pn=0;LVS.psum=0;LVS.pmax=0;LVS.pslow=0;LVS.pfrom=now;
  try{window.adAction('perfLog',line,'');}catch(x){}}
setInterval(lvsLog,60000);
(function(){if(window.AD_MODEL)adUpdate(window.AD_MODEL);else draw(0);})();
