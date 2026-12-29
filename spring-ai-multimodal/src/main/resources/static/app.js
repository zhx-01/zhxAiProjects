'use strict';
const $ = id => document.getElementById(id);
const create = (tag, text='', cls='') => {
  const el = document.createElement(tag);
  el.textContent = text; // 识别文本、文件名和模型输出一律作为纯文本渲染
  el.className = cls;
  return el;
};
const action = (label, run, cls) => {
  const btn = create('button',label,cls);
  btn.type = 'button';
  btn.onclick = run;
  return btn;
};
const dialog = $('details');
const intro = $('intro');
const uploads = {images:[],documents:[],audio:[]};
let token, id = crypto.randomUUID(), busy=false, turns=0, recorder, recording=false;
const urls = [];
const urlFor = file => {
  const url = URL.createObjectURL(file);
  urls.push(url);
  return url;
};
const statusText = text => $('status').textContent = text;

function initial() {
  $('detail').replaceChildren();
  $('turn').textContent = '';
  for (const [k,v] of [
    ['截图与录音','逐张核对页面提示、错误码和时间，查看语音转写。'],
    ['检索过程','查看改写后的问题、Milvus、ES BM25 与手册命中情况。'],
    ['来源原文','点击回答中的引用编号，核对工单要求和 PDF 页码。']
  ]) {
    const hint=create('div','','hint');
    hint.append(create('b',k),create('p',v));
    $('detail').append(hint);
  }
}
function lock(value) {
  busy=value;
  document.querySelectorAll('form button, #examples button, #reset').forEach(b => b.disabled=value);
  $('question').disabled=value;
  if (recording) $('mic').disabled=false;
}
function showFiles() {
  $('attachments').replaceChildren();
  for (const [key,files] of Object.entries(uploads)) {
    files.forEach((file,i) => {
      $('attachments').append(action(file.name+'  ×',() => {files.splice(i,1);showFiles();}));
    });
  }
}
function clearForm() {
  $('question').value='';
  Object.keys(uploads).forEach(k => uploads[k]=[]);
  showFiles();
}
async function request(path,data) {
  const response=await fetch('/api/multimodal/'+path,data ? {
    method:'POST',headers:{'X-CSRF-TOKEN':token},body:data
  } : {});
  const result=await response.json().catch(() => ({}));
  if (!response.ok) throw Error(result.error || '会话失效或请求失败，请刷新后重试');
  return result;
}

function showDetails(data,n,open=false,target='') {
  const {vision,transcript,pages,reply}=data;
  const t=reply.trace, area=$('detail');
  area.replaceChildren();
  $('turn').textContent='第 '+n+' 轮';
  const heading = title => area.append(create('h3',title));
  const panel = (title,...lines) => {
    const box=create('div','','panel');
    box.append(create('b',title));
    lines.filter(Boolean).forEach(l => box.append(create('p',l)));
    area.append(box);
  };
  vision?.screenshots.forEach((s,i) => panel('截图 '+(i+1)+'　'+(s.errorCode || '未显示错误码'),
    [s.systemName,s.errorMessage].filter(Boolean).join(' · '),s.occurredAt));
  if (vision?.difference) panel('前后变化',vision.difference);
  if (transcript) panel('语音转写',transcript);
  if (pages.length) panel('会话手册',pages[0].split(' · ')[0]+'　已解析 '+pages.length+' 页');
  heading('检索过程');
  const list = a => a.join('、') || '未命中';
  panel('独立检索句',t.rewritten);
  panel('多路召回','Milvus　'+list([...new Set(Object.values(t.vector).flat())]),
    'ES BM25　'+list(t.bm25),'完整错误码　'+list(t.keywords),
    pages.length ? 'PDF　'+list(t.pdf):'');
  const fusion = Object.entries(t.fused).map(([k,v]) => k+' '+v.toFixed(5)).join('  /  ');
  panel('RRF 融合与重排',fusion,'最终入选　'+list(t.ranked));
  heading('来源原文');
  let focus;
  if (!reply.sources.length) area.append(create('p','本轮没有通过校验的来源。'));
  Object.entries(t.references).forEach(([ref,text],i) => {
    const details=create('details');
    const index = data.ids.indexOf(ref);
    const file = ref.startsWith('pdf-') ? pages.find(p => p.endsWith('第 '+ref.split('-')[1]+' 页')) : 'sso-'+ref+'.md';
    details.append(create('summary','['+(index+1)+'] '+(file||ref)),create('p',text));
    details.open = ref===target;
    if (details.open) focus=details;
    area.append(details);
  });
  if (open) dialog.classList.add('open');
  dialog.scrollTop=0;
  if (focus) focus.scrollIntoView({block:'nearest'});
}
function showTurn(data,q) {
  const n=++turns;
  const article=create('article'), files=create('div','','files');
  for (const file of uploads.images) {
    const img=create('img');
    img.src=urlFor(file);img.alt=file.name;img.tabIndex=0;
    img.onclick=() => {$('large').src=img.src;$('viewer').showModal();};
    img.onkeydown=e=>{if(e.key==='Enter')img.click();};
    files.append(img);
  }
  for (const file of uploads.documents) files.append(create('span',file.name,'tag'));
  for (const file of uploads.audio) {
    const player=create('audio');
    player.controls=true;player.src=urlFor(file);files.append(player);
  }
  const {answer,trace}=data.reply;
  article.append(files,create('div',q || data.transcript || '请分析附件','ask'),
    create('div','IT 服务台　·　第 '+n+' 轮','agent'));
  const answerEl=create('div','','answer');
  data.ids=[];
  const parts = answer.split(/(\[[^\]]+\])/g);
  parts.forEach(part => {
    const ref=part.slice(1,-1);
    if (part.startsWith('[') && Object.hasOwn(trace.references,ref)) {
      if (!data.ids.includes(ref)) data.ids.push(ref);
      answerEl.append(action('['+(data.ids.indexOf(ref)+1)+']',()=>showDetails(data,n,true,ref),'ref'));
    } else {
      for (const token of part.split(/(SSO-\d{3}\b)/gi)) {
        answerEl.append(/^SSO-\d{3}$/i.test(token) ? create('span',token,'error-code') : document.createTextNode(token));
      }
    }
  });
  const tools=create('div','','tools');
  tools.append(action('检索过程',()=>showDetails(data,n,true)));
  if (data.ids.length) tools.append(action('来源引用 · '+data.ids.length,
    ()=>showDetails(data,n,true,data.ids[0])));
  if ('speechSynthesis' in window) {
    const btn=action('朗读',()=>{
      if (speechSynthesis.speaking) {speechSynthesis.cancel();btn.textContent='朗读';return;}
      const speech=new SpeechSynthesisUtterance(answer.replace(/\[[^\]]+\]/g,''));
      speech.lang='zh-CN';speech.onend=speech.onerror=()=>btn.textContent='朗读';
      btn.textContent='停止朗读';speechSynthesis.speak(speech);
    });
    tools.append(btn);
  }
  article.append(answerEl,tools);
  intro.hidden=true;
  $('chats').append(article);
  showDetails(data,n);
  requestAnimationFrame(()=>$('chats').scrollTop=$('chats').scrollHeight);
}

$('composer').onsubmit=async e=>{
  e.preventDefault();
  if(busy)return;
  const question=$('question').value.trim();
  if(!question && !Object.values(uploads).flat().length)return statusText('请输入问题或选择附件');
  const body=new FormData();
  body.append('question',question);
  body.append('conversationId',id);
  for (const [key,items] of Object.entries(uploads)) {
    for (const file of items) body.append(key,file);
  }
  lock(true);statusText('正在处理输入并检索手册…');
  try{
    const data=await request('chat',body);
    showTurn(data,question);
    clearForm();statusText('');
  }catch(e){statusText(e.message);}
  finally{lock(false);}
};
$('question').onkeydown=e=>{
  if(e.key==='Enter' && !e.shiftKey && !e.isComposing){e.preventDefault();$('composer').requestSubmit();}
};
document.querySelectorAll('[data-file]').forEach(btn=>{
  const key=btn.dataset.file;
  btn.onclick=()=>$(key).click();
  $(key).onchange=()=>{
    const files=Array.from($(key).files);$(key).value='';
    if(!files.length)return;
    if(key==='images' && uploads.images.length+files.length>3)return statusText('最多三张截图');
    uploads[key]=key==='images'?uploads.images.concat(files):files;
    statusText('');showFiles();
  };
});
document.querySelectorAll('[data-case]').forEach(btn=>btn.onclick=async()=>{
  const i=Number(btn.dataset.case);
  const examples=[['before.png'],['before.png','after.png'],['after.png','SSO-guide.pdf','question.wav']];
  lock(true);
  try{
    const files=await Promise.all(examples[i].map(async name=>{
      const response=await fetch('/samples/'+name);
      if(!response.ok)throw Error('无法加载样例，请从 samples 目录手动选择');
      const blob=await response.blob();
      return new File([blob],name,{type:blob.type});
    }));
    clearForm();
    files.forEach(f=>uploads[f.name.endsWith('.pdf')?'documents':f.name.endsWith('.wav')?'audio':'images'].push(f));
    $('question').value=['我需要重置密码吗？','两张截图有什么变化？接下来怎么处理？','请结合截图和手册回答录音里的问题。'][i];
    statusText('已载入教学样例，点击发送后才会调用模型。');showFiles();
  }catch(e){statusText(e.message);}finally{lock(false);}
});
$('mic').onclick=async()=>{
  if(recording){if(recorder?.state==='recording')recorder.stop();return;}
  lock(true);
  const done=file=>{
    recording=false;lock(false);
    $('mic').textContent='录音';$('mic').classList.remove('on');
    if(file){uploads.audio=[file];showFiles();statusText('录音已就绪，可随问题一起发送。');}
    else statusText('无法录音，请检查麦克风权限，或上传 WAV 文件。');
  };
  try {
    recorder=await startRecording(done,()=>done(null));
    recording=true;$('mic').disabled=false;$('mic').textContent='停止';$('mic').classList.add('on');
    statusText('录音中，最长 30 秒。');
  }catch{done(null);}
};
$('reset').onclick=async()=>{
  lock(true);
  try{
    const data=new FormData();data.append('conversationId',id);
    await request('reset',data);
    id=crypto.randomUUID();turns=0;
    window.speechSynthesis?.cancel();
    urls.splice(0).forEach(url=>URL.revokeObjectURL(url));
    clearForm();$('chats').replaceChildren(intro);intro.hidden=false;
    initial();dialog.classList.remove('open');statusText('');
  }catch(e){statusText(e.message);}finally{lock(false);}
};
$('close').onclick=()=>dialog.classList.remove('open');
$('dismiss').onclick=()=>$('viewer').close();
initial();lock(true);
request('csrf').then(data=>{token=data.token;$('identity').textContent=data.user;lock(false);})
  .catch(e=>statusText(e.message));
