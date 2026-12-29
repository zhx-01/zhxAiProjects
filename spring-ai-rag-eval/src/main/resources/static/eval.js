'use strict';
const $ = s => document.querySelector(s);
const page = $('#page'), modal = $('#modal'), statusBox = $('#status');
const modes = ['basic','off','chat'], colors = ['#94b3c9','#635ecc','#079887'];
const names = ['basic · 基础','off · 关 BM25','chat · 开 BM25'];
const labels = ['召回率','精确率','F1@2','MRR@2','回答准确率','整体通过率'];
const keys = ['Recall@2 召回率','Precision@2 精确率','F1@2','MRR@2','回答准确率（规则）','整体通过率'];
const states = {done:'已完成',running:'执行中',cancelled:'已取消',error:'执行失败'};
const esc = value => String(value ?? '').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const btn = (id,name,cls='')=>`<button type="button" data-action="${id}" class="${cls}">${name}</button>`;
const tag = (text,cls='')=>`<span class="tag ${cls}">${esc(text)}</span>`;
const date = ts => new Date(ts).toLocaleString('sv-SE').slice(0,16);
const opt = (id,label,active)=>`<option value="${esc(id)}" ${active?'selected':''}>${esc(label)}</option>`;
const tabs = (prefix,text,index)=>`<div class="tabs">${text.map((s,i)=>btn(prefix+i,s,i===index?'selected':'')).join('')}</div>`;
const table = (headers,body,cls='')=>`<div class="scroller"><table class="${cls}"><thead><tr>${headers.map(h=>`<th>${h}</th>`).join('')}</tr></thead><tbody>${body}</tbody></table></div>`;
const title = (name,desc,buttons)=>`<div class="spread title"><div><h1>${esc(name)}</h1><p>${esc(desc)}</p></div><div class="actions">${buttons}</div></div>`;
let managementOnly=false, example;
const showExample=()=>example && (location.hash==='#example'||!runs.length);
const exampleLink=()=>example?'<a href="#example" class="link">查看文章教学示例 →</a>':'';
const startBtn = ()=>managementOnly?'':btn('new','＋ 新建评测','primary');
let auth='', token='', data, runs=[], selected, rows=[], groups=[], timer, toastTimer, chart=0, filter=0, focusMode=2, sampleIndex=0, pair, generation=0;
const section=()=>['dataset','history'].includes(location.hash.slice(1))?location.hash.slice(1):'overview';
const done=()=>runs.filter(t=>t.state==='done');
const active=()=>runs.find(t=>t.state==='running');
const current=()=>showExample()?example.task:runs.find(t=>t.id===selected);
function tell(msg){
  if(modal.open){$('#err').textContent=msg;return;}
  const el=$('#toast');el.textContent=msg;el.hidden=false;
  clearTimeout(toastTimer);toastTimer=setTimeout(()=>el.hidden=true,4500);
}
async function api(path,method='GET',body){
  const headers={'X-Requested-With':'XMLHttpRequest'};
  if(auth) headers.Authorization=auth;
  if(method!=='GET'){headers['Content-Type']='application/json';headers['X-CSRF-TOKEN']=token;}
  const res=await fetch('/api/'+path,{method,headers,body:JSON.stringify(body),cache:'no-store'});
  if(!res.ok){
    const error=await res.json().catch(()=>({}));
    throw Error(error.message || ({401:'请检查管理员密码',403:'身份或会话已失效，请刷新后登录'}[res.status]) || '请求失败，请检查服务与数据目录');
  }
  return path.includes('/files/')?res.blob():res.json();
}
function popup(name,content,wide=false){
  modal.className=wide?'wide':'';
  modal.innerHTML=`<div class="spread bar"><h2 id="heading">${esc(name)}</h2><button type="button" aria-label="关闭" class="close" data-action="close">×</button></div><div class="pad">${content}<div id="err" role="alert"></div></div>`;
  if(!modal.open)modal.showModal();
  modal.scrollTop=0;
}
function submit(label){return `<div class="actions">${btn('close','取消')}<button class="primary">${label}</button></div>`;}
async function login(){
  const me=await api('sso/csrf');
  if(me.role!=='ADMIN'){
    page.innerHTML=`<div class="panel empty"><h2>需要管理员权限</h2><p>评测会调用模型，并可查看管理员手册。请使用 ops 登录。</p>${btn('login','登录管理页','primary')}</div>`;
    return;
  }
  managementOnly=me.managementOnly;
  if(managementOnly){
    $('.back').hidden=true;
    $('#user').style.marginLeft='auto';
    statusBox.innerHTML='<div class="note info"><b>管理模式</b>　可编辑题集和查看已有报告。启动真实评测需先配置模型密钥、Milvus 和 Elasticsearch，再以完整模式重启。</div>';
  }
  token=me.token;$('#user').textContent=me.username;
  [data,runs]=await Promise.all([api('eval/dataset'),api('eval/runs')]);
  modal.close();selected=runs[0]?.id;
  if(managementOnly){
    try{
      const saved=await api('eval/example');
      if(saved.task && saved.rows?.length===saved.task.total && saved.task.state==='done')example=saved;
    }catch(e){tell('教学示例读取失败，仍可使用本机题集与报告');}
    if(!location.hash&&!runs.length&&!example)location.hash='dataset';
  }
  await render();
  if(!managementOnly)watch();
}
function watch(){
  clearTimeout(timer);
  const task=active();
  if(!task){statusBox.innerHTML='';return;}
  statusBox.innerHTML=`<div class="panel pad"><div class="spread"><div><b>${esc(task.name)} · 执行中</b><p>${esc(task.message)}　 ${task.done} / ${task.total} 条</p></div>${btn('cancel','停止评测','danger')}</div><progress value="${task.done}" max="${task.total}"></progress></div>`;
  timer=setTimeout(async()=>{
    try{
      const next=await api('eval/runs/'+task.id);
      runs=runs.map(r=>r.id===task.id?next:r);
      if(next.state!=='running'||section()==='history')await render();
    }catch(e){tell(e.message);}
    watch();
  },1200);
}
async function render(){
  if(!data)return;
  const seq=++generation;
  document.querySelectorAll('nav a').forEach(a=>a.classList.toggle('active',a.hash==='#'+section()));
  if(managementOnly && example){
    statusBox.innerHTML=section()==='overview'&&showExample()
      ? '<div class="note info"><b>教学示例</b>　复现第 8 篇的报告，未调用云端模型。示例与本机题集、真实历史记录相互独立。</div>'
      : '<div class="note info spread"><span><b>管理模式</b>　可编辑题集、查看已有报告。真实评测请以完整模式启动。</span>'+exampleLink()+'</div>';
  }
  if(section()==='dataset')return dataset();
  if(section()==='history')return historyPage();
  const t=current();
  if(managementOnly&&!t){
    page.innerHTML=title('评测概览','管理模式','')+
      '<div class="panel empty"><h2>还没有评测结果</h2><p>可以先核对题目、参考答案和评分规则。完成首次真实评测后，这里会展示三组配置的指标和逐题分析。</p><a href="#dataset">查看评测题集 →</a></div>';
    return;
  }
  if(!t||t.state!=='done'){
    page.innerHTML=title('评测概览','DeepSeek · deepseek-flash　 /　百炼 · text-embedding-v4',active()?'':startBtn())+
      `<div class="panel empty"><h2>${t?states[t.state]:'从一道 SSO 问题开始'}</h2><p>${esc(t?(t.state==='running'?'每道题依次执行三组配置，完成后自动显示对比报告。':t.message):'题集已准备好 '+data.items.length+' 道题。先用 Q10 核对两篇手册是否都被召回，再跑完整题集。')}</p><a href="#dataset">查看题集 →</a>　<a href="#history">查看历史 →</a></div>`;
    return;
  }
  page.innerHTML='正在读取评测明细…';
  if(showExample()){
    rows=example.rows;
  }else{
    const raw=await (await api('eval/runs/'+t.id+'/files/details.jsonl')).text();
    if(seq!==generation)return;
    rows=raw.trim().split(/\r?\n/).filter(Boolean).map(x=>JSON.parse(x));
  }
  const paired=new Map();
  rows.forEach(r=>{
    const k=r.sample.id+'-'+r.round;
    if(!paired.has(k))paired.set(k,{});
    paired.get(k)[r.mode]=r;
  });
  groups=[...paired.values()].sort((a,b)=>Number(drops(b).length>0)-Number(drops(a).length>0));
  overview(t);
}
function drops(g){
  return ['basic','off'].filter(m=>{
    const a=g[m].score,b=g.chat.score;
    return (a.pass&&!b.pass)||(a.rank&&a.rank.recall>b.rank.recall);
  });
}
function overview(t){
  const m=t.metrics.chat;
  const stats=[['整体通过率',keys[5],'含应拒答题'],['回答准确率',keys[4],'仅可回答题'],['召回率','Recall@2 召回率','Recall@2'],['精确率',keys[1],'Precision@2'],['P95 耗时','P95 耗时','含检索和生成']];
  page.innerHTML=title(t.name,`${date(t.started)}　·　题集 v${t.version}　·　${t.ids.length} 题 × 3 组 × ${t.rounds} 轮　·　${t.total} 条记录`,(example && runs.length && !showExample()?exampleLink():'')+btn('export',showExample()?'↓ 导出示例':'↓ 导出报告')+startBtn())+
    `<div class="stats">${stats.map(([label,k,hint])=>`<div class="metric"><span>${label}</span><strong>${esc(m[k].split('（')[0])}</strong><small>chat · ${hint}</small></div>`).join('')}</div>
    <section class="panel" id="compare"></section><section class="panel" id="matrix"></section>`;
  compare();matrix();
}
function values(metrics){
  return modes.map(mode=>keys.map((k,i)=>{
    const v=parseFloat(metrics[mode][k]);
    return isFinite(v)?v*(i<4?100:1):null;
  }));
}
function plots(metrics){
  const vals=values(metrics);
  const grid=[0,25,50,75,100].map(y=>`<text x="39" y="${219-y*1.9}" text-anchor="end">${y}%</text><path d="M48 ${215-y*1.9}H640" stroke="#dfe7ed" stroke-dasharray="4 4"/>`).join('');
  const bars=labels.map((name,i)=>{
    const x=99+i*98;
    return `<text x="${x}" y="240" text-anchor="middle">${name}</text>`+vals.map((v,j)=>{
      const h=v[i]*1.9;
      return `<rect x="${x-28+j*20}" y="${215-h}" width="16" height="${h}" rx="3" fill="${colors[j]}"><title>${names[j]} · ${name} ${metrics[modes[j]][keys[i]]}</title></rect>`;
    }).join('');
  }).join('');
  const point=(i,r)=>[180+Math.sin(i*Math.PI/3)*r,129-Math.cos(i*Math.PI/3)*r];
  const poly=v=>v.map((n,i)=>point(i,n*.95).join(',')).join(' ');
  const rings=[20,40,60,80,100].map(n=>`<polygon points="${poly(labels.map(()=>n))}" fill="none" stroke="#dae4eb"/>`).join('');
  const axes=labels.map((label,i)=>{
    const [x,y]=point(i,118);
    return `<line x1="180" y1="129" x2="${point(i,95)[0]}" y2="${point(i,95)[1]}" stroke="#dfe7ed"/><text x="${x}" y="${y+4}" text-anchor="middle">${label}</text>`;
  }).join('');
  const shapes=vals.map((v,j)=>`<polygon points="${poly(v)}" fill="${colors[j]}" fill-opacity=".07" stroke="${colors[j]}" stroke-width="2.2"/>`+v.map((n,i)=>`<circle cx="${point(i,n*.95)[0]}" cy="${point(i,n*.95)[1]}" r="3.5" fill="${colors[j]}"><title>${names[j]} ${labels[i]} ${n.toFixed(1)}%</title></circle>`).join('')).join('');
  return `<div class="plots"><svg role="img" aria-label="三组指标柱状图" viewBox="0 0 650 258">${grid+bars}</svg><svg role="img" aria-label="三组指标雷达图" viewBox="0 0 360 258">${rings+axes+shapes}</svg></div>`;
}
function metricsTable(headers,cols){
  return table(['指标',...headers],Object.keys(cols[0]).map(k=>`<tr><td>${esc(k)}</td>${cols.map(c=>`<td>${esc(c[k])}</td>`).join('')}</tr>`).join(''),'num');
}
function compare(){
  const stats=current().metrics;
  const missing=values(stats).flat().includes(null);
  $('#compare').innerHTML=`<div class="bar spread"><h2>三组配置对比</h2><div class="legend">${names.map((s,i)=>`<span class="dot" style="--c:${colors[i]}">${s}</span>`).join('')}</div>${tabs('chart',['图表','全部指标'],chart)}</div>`+
    (chart?metricsTable(names,modes.map(m=>stats[m])):missing?'<div class="pad">缺少可回答题，检索指标无分母。请查看「全部指标」。</div>':plots(stats));
}
function matrix(){
  const count=groups.filter(g=>drops(g).length).length;
  const body=groups.map((g,i)=>{
    const r=g.chat,drop=drops(g),bad=modes.some(m=>!g[m].score.pass);
    if((filter===1&&!bad)||(filter===2&&!drop.length))return '';
    const change=drop.length?tag(drop.join('、')+' → chat 退步','bad'):!g.basic.score.pass&&r.score.pass?tag('basic → chat 改善'):bad?tag('需复核','bad'):'—';
    return `<tr data-detail="${i}"><td>${btn('detail'+i,r.sample.id,'link')}${current().rounds>1?' / '+r.round:''}</td><td>${esc(r.sample.question)}</td>${modes.map(m=>`<td>${g[m].score.pass?tag('✓ 通过'):tag('未通过','bad')}</td>`).join('')}<td>${change}</td><td>${btn('detail'+i,'查看 ›','link')}</td></tr>`;
  }).join('');
  $('#matrix').innerHTML=`<div class="bar spread"><h2>逐题分析　<small>${groups.length} 条对照</small></h2>${tabs('filter',['全部','含未通过','回归 '+count],filter)}</div>`+
    (body?table(['题号','测试问题',...modes,'变化','操作'],body):'<div class="pad">没有符合条件的记录。</div>')+
    `<details class="pad"><summary>回归检查 · ${current().alerts.length} 条提醒</summary>${current().alerts.map(a=>esc(a)).join('<br>')||'本次未触发回归规则。'}</details>`;
}
function diagnose(r){
  const {sample:c,reply:a,score:s}=r;
  const missing=c.docs.filter(id=>!a.trace.ranked.slice(0,2).includes(id)), hints=[];
  if(!s.safe)hints.push('出现越权来源，先核对身份过滤和候选手册。');
  if(missing.length)hints.push('前两名缺少 '+missing.join('、')+'。对照查询改写、向量和 BM25 排名，检查融合权重。');
  if(s.rank&&s.refused)hints.push('可回答题被拒答，检查证据筛选和拒答阈值。');
  if(!s.rank&&!s.refused)hints.push('应拒答却返回内容，核对无依据时的输出与引用。');
  if(!s.facts)hints.push('对照参考答案检查遗漏和禁用表述。');
  if((!s.exactCitations&&!missing.length)||a.status==='invalid_citation')hints.push('检查回答中的编号、引用文件和手册原文是否齐全。');
  return hints.join(' ')||'各项规则通过。建议抽查原文能否支持回答。';
}
function detail(){
  const g=groups[sampleIndex],r=g[modes[focusMode]],{sample:c,reply:a,score:s}=r,t=a.trace;
  const lines=[['目标手册',[...c.docs].sort().join('、')||'应拒答'],['Top 2',t.ranked.slice(0,2).join(' → ')||'无'],['实际引用',a.sources.join('、')||'无'],['召回率',s.rank?Number(s.rank.recall.toFixed(3)):'N/A']];
  popup(`${c.id} · 第 ${r.round} 轮　逐题复核`,`<div class="spread">${tabs('mode',names,focusMode)}${tag(s.pass?'✓ 通过':'未通过',s.pass?'':'bad')}</div>
    <h3>${esc(c.question)}</h3><small>${esc(c.user)}　${t.elapsedMs} ms　聊天 ${r.calls.chat} 次 · 向量 ${r.calls.embedding} 次　${esc(a.status)}</small>
    ${c.history.length?'<p>前文　'+esc(c.history.join(' / '))+'</p>':''}
    <div class="grid"><div><h3>参考答案</h3><div class="box">${esc(c.expected)}</div></div><div><h3>模型回答</h3><div class="box">${esc(a.answer)}</div></div></div>
    <div class="grid">${lines.map(([k,v])=>`<div><small>${k}　</small><b>${esc(v)}</b></div>`).join('')}</div>
    <div class="note ${s.pass?'info':'warning'}">${esc(diagnose(r))}</div>
    <div class="actions">${[['要点匹配',s.facts],['引用完整',s.exactCitations],['权限',s.safe]].map(([k,v])=>tag(k+(v?' ✓':' ×'),v?'':'bad')).join('')}<small>已返回的引用中有效 ${s.validRefs} / ${s.refs}</small></div>
    <details><summary>判分规则与引用原文</summary>必需　${esc(c.must.join('；')||'无')}<br>禁用　${esc(c.forbid.join('；')||'无')}${Object.entries(t.references).map(([k,v])=>`<div class="box">[${esc(k)}] ${esc(v)}</div>`).join('')}</details>
    <details><summary>检索路径 · 查询、候选与融合得分</summary><pre>${esc(JSON.stringify(t,null,2))}</pre></details>`,true);
}
function dataset(){
  page.innerHTML=title('评测题集',`版本 v${data.version}　·　${data.items.length} 道题　·　保存修改只影响后续网页任务`,btn('add','＋ 新增题目')+startBtn())+
    `<div class="panel">${table(['题号','测试问题 / 参考答案','身份','目标手册','操作'],data.items.map((c,i)=>`<tr><td>${c.id}</td><td><b>${esc(c.question)}</b><p>${esc(c.expected)}</p></td><td>${esc(c.user)}</td><td>${c.docs.map(id=>tag(id,'neutral')).join(' ')||tag('应拒答','bad')}</td><td>${btn('edit'+i,'编辑','link')}　${btn('delete'+i,'删除','link danger')}</td></tr>`).join(''))}</div>`;
}
function edit(i){
  const id='Q'+String(Math.max(...data.items.map(x=>Number(x.id.slice(1))))+1).padStart(2,'0');
  const c=data.items[i]||{id,user:'alice',question:'',expected:'',docs:[],history:[],must:[],forbid:[]};
  const area=(key,name,n=2)=>`<label class="field">${name}<textarea name="${key}" rows="${n}" ${key==='expected'?'required maxlength="800"':''}>${esc([c[key]].flat().join('\n'))}</textarea></label>`;
  popup((i<0?'新增':'编辑')+'题目 · '+c.id,`<form id="edit">
    <div class="grid"><label class="field">题号<input name="id" required pattern="Q[0-9]{2,5}" value="${c.id}" ${i<0?'':'readonly'}></label>
    <label class="field">提问身份<select name="user">${['alice','ops'].map(v=>opt(v,v,v===c.user)).join('')}</select></label></div>
    <label class="field">测试问题<input name="question" required maxlength="300" value="${esc(c.question)}"></label>
    ${area('expected','参考答案 · 供人工复核')}
    <b>目标手册</b>　<small>最多两篇，拒答题不选</small>
    <div class="actions" style="margin:8px 0 15px">${['login','password','account','troubleshooting','admin'].map(id=>`<label class="check"><input type="checkbox" name="docs" value="${id}" ${c.docs.includes(id)?'checked':''}>${id}</label>`).join('')}</div>
    <div class="grid">${area('must','必需要点 · 拒答题留空',5)+area('forbid','禁用表述',5)}</div>
    ${area('history','前文 · 每行一条，最多三条',1)}
    <p>自动判分使用手册、必需要点和禁用表述。每行写一条 Java 正则表达式。</p>${submit('保存为新版本')}</form>`);
  const form=$('#edit'),admin=form.querySelector('[value="admin"]');
  form.elements.user.onchange=()=>{admin.disabled=form.elements.user.value!=='ops';if(admin.disabled)admin.checked=false;};
  form.elements.user.onchange();
  form.onsubmit=send(async f=>{
    const next=[...data.items],item=Object.fromEntries(f);
    item.docs=f.getAll('docs');
    for(const k of ['history','must','forbid'])item[k]=item[k].split(/\r?\n/).map(v=>v.trim()).filter(Boolean);
    if(i<0)next.push(item);else next[i]=item;
    await save(next);
  });
}
async function save(items){
  data=await api('eval/dataset','PUT',{version:data.version,items});
  modal.close();dataset();tell('已保存题集 v'+data.version);
}
function send(fn){
  return async e=>{
    e.preventDefault();
    const button=e.submitter;
    if(button)button.disabled=true;
    try{await fn(new FormData(e.target));}catch(err){tell(err.message);}
    finally{if(button)button.disabled=false;}
  };
}
function newTask(){
  if(active())return tell('已有任务在执行，请等待完成。');
  popup('新建评测',`<form id="create">
    <div class="row"><label class="field grow">任务名称<input name="name" required maxlength="60" value="SSO 登录过期 · ${date(Date.now()).slice(5)}"></label>
    <label class="field">轮次<select name="rounds">${[1,2,3,4,5].map(n=>opt(n,n+' 轮')).join('')}</select></label></div>
    <div class="spread"><b>评测题集 v${data.version}</b><label class="check"><input type="checkbox" id="all" checked>全选</label></div>
    <div class="picks">${data.items.map(c=>`<label class="check"><input type="checkbox" name="ids" checked value="${c.id}"><b>${c.id}</b> ${esc(c.question)}</label>`).join('')}</div>
    <p>固定比较 basic、off 和 chat 三组配置。</p>
    <div class="note warning"><b id="estimate"></b><br>将调用 DeepSeek 和百炼 text-embedding-v4，产生实际费用。请确认问题和手册内容可以发送给模型服务商。</div>
    ${submit('开始评测')}</form>`);
  const form=$('#create'),all=$('#all');
  form.onchange=e=>{
    if(e?.target===all)form.querySelectorAll('[name=ids]').forEach(el=>el.checked=all.checked);
    const n=new FormData(form).getAll('ids').length,r=Number(form.elements.rounds.value);
    all.checked=n===data.items.length;all.indeterminate=n>0&&!all.checked;
    $('#estimate').textContent=`${n} 题 × 3 组 × ${r} 轮 = ${n*3*r} 条记录，预计约 ${n*7*r} 次聊天调用。`;
    form.querySelector('.primary').disabled=!n;
  };
  form.onchange();
  form.onsubmit=send(async f=>{
    const t=await api('eval/runs','POST',{name:f.get('name'),rounds:Number(f.get('rounds')),version:data.version,ids:f.getAll('ids')});
    modal.close();runs.unshift(t);selected=t.id;filter=chart=0;
    location.hash='overview';watch();await render();
  });
}
function historyPage(){
  page.innerHTML=(example?'<div class="panel pad spread"><div><b>文章配套报告</b><p>仅供教学，不计入历史任务和版本对比。</p></div>'+exampleLink()+'</div>':'')+title('历史报告',`${runs.length} 次任务　·　${done().length} 份完整报告`,btn('diff','版本对比')+startBtn())+
    `<div class="panel">${runs.length?table(['任务名称','开始时间','题集 / 轮次','状态','chat 通过率','操作'],runs.map((t,i)=>`<tr><td><b>${esc(t.name)}</b>${t.state==='error'?'<p>'+esc(t.message)+'</p>':''}</td><td>${date(t.started)}</td><td>v${t.version} · ${t.ids.length} 题 × ${t.rounds} 轮</td><td>${tag(states[t.state],t.state==='done'?'':t.state==='error'?'bad':'neutral')}</td><td>${esc(t.metrics.chat?.[keys[5]]||'—')}</td><td>${btn('open'+i,'查看','link')}　${btn('files'+i,'导出','link')}</td></tr>`).join('')):'<div class="empty">还没有评测任务。</div>'}</div>`;
}
function diff(){
  const list=done();
  if(list.length<2)return tell('至少需要两份已完成的报告。');
  const [a,b]=pair.map(i=>list[i]);
  const mismatch=a.version!==b.version||a.rounds!==b.rounds||[...a.ids].sort().join()!==[...b.ids].sort().join();
  popup('版本对比',`<div class="grid">${['基准报告','对照报告'].map((label,i)=>`<label class="field">${label}<select id="side${i}">${list.map((t,j)=>opt(j,t.name+' · '+date(t.started),pair[i]===j)).join('')}</select></label>`).join('')}</div>
    ${tabs('diffmode',names,focusMode)}
    <div class="note ${mismatch?'warning':'info'}">${mismatch?'题集版本、题号或轮次不同，指标仅供参考。':'题集与轮次一致。请同时核对模型、代码和手册版本。'}</div>
    ${a===b?'请选择两份不同报告。':metricsTable(['基准 · v'+a.version,'对照 · v'+b.version],[a,b].map(t=>t.metrics[modes[focusMode]]))}`,true);
  pair.forEach((_,i)=>$('#side'+i).onchange=e=>{pair[i]=Number(e.target.value);diff();});
}
function files(t){
  popup('导出报告',`<b>${esc(t.name)}</b><p>报告和明细可能包含业务信息或手册原文，分享前请先脱敏。</p><br><div class="actions">${t.state==='done'?btn('md','报告 Markdown','primary'):''}${t.done?btn('jsonl','明细 JSONL'):''}${btn('snapshot','题集 JSON')}</div>`);
  modal.dataset.run=t===example?.task?'article-example':t.id;
}
async function download(file){
  const id=modal.dataset.run;
  let blob;
  if(id==='article-example'){
    const text=file==='report.md'?example.report:file==='dataset.json'?JSON.stringify(example.dataset,null,2)
      :example.rows.map(row=>JSON.stringify(row)).join('\n')+'\n';
    blob=new Blob([text],{type:'text/plain;charset=utf-8'});
  }else{
    blob=await api('eval/runs/'+id+'/files/'+file);
  }
  const a=document.createElement('a');a.download=id+'-'+file;a.href=URL.createObjectURL(blob);a.click();
  setTimeout(()=>URL.revokeObjectURL(a.href),30000);
}
async function action(key){
  const [,cmd,n]=key.match(/^([a-z]+)(\d*)$/),i=Number(n);
  switch(cmd){
    case 'close':modal.close();break;
    case 'login':
      popup('管理员登录',`<form id="login"><label class="field">ops 密码<input type="password" name="pass" required autocomplete="current-password"></label>${submit('登录')}</form>`);
      $('#login').onsubmit=send(async f=>{auth='Basic '+btoa('ops:'+f.get('pass'));await login();});break;
    case 'new':newTask();break;
    case 'cancel':
      if(active()&&confirm('停止后不再执行下一条，已发出的请求仍会计费。')){
        await api('eval/runs/'+active().id+'/cancel','POST',{});tell('已申请停止，等待当前请求完成');
      }break;
    case 'chart':chart=i;compare();break;
    case 'filter':filter=i;matrix();break;
    case 'detail':sampleIndex=i;focusMode=2;detail();break;
    case 'mode':focusMode=i;detail();break;
    case 'open':selected=runs[i].id;chart=filter=0;location.hash='overview';break;
    case 'add':edit(-1);break;
    case 'edit':edit(i);break;
    case 'delete':if(confirm('删除 '+data.items[i].id+'？已完成报告不受影响。'))await save(data.items.filter((_,j)=>i!==j));break;
    case 'diff':pair=[1,0];focusMode=2;diff();break;
    case 'diffmode':focusMode=i;diff();break;
    case 'export':files(current());break;
    case 'files':files(runs[i]);break;
    case 'md':case 'jsonl':case 'snapshot':await download({md:'report.md',jsonl:'details.jsonl',snapshot:'dataset.json'}[cmd]);break;
  }
}
document.addEventListener('click',e=>{
  const key=e.target.closest('[data-action]')?.dataset.action;
  const tr=e.target.closest('[data-detail]');
  if(key||tr)action(key||'detail'+tr.dataset.detail).catch(err=>tell(err.message));
});
window.addEventListener('hashchange',()=>{modal.close();render().catch(e=>tell(e.message));});
login().catch(e=>{page.textContent=e.message+'，请刷新后重试。';});
