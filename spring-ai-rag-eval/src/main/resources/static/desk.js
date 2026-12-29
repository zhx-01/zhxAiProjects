"use strict";
const $ = id => document.getElementById(id);
const paths = {
  headset:"M3 14v-2a9 9 0 0 1 18 0v3a5 5 0 0 1-5 5h-3M3 11h4v6H5a2 2 0 0 1-2-2zM21 11h-4v6h2a2 2 0 0 0 2-2zM11 20h3",
  search:"M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6",
  layers:"M2 7l10-5 10 5-10 5zM2 12l10 5 10-5M2 17l10 5 10-5",
  flow:"M6 8V16M6 12h8q4 0 4 4M3 3h6v5H3zM3 16h6v5H3zM15 16h6v5h-6z",
  plus:"M5 12h14M12 5v14", up:"M12 20V4M5 11l7-7 7 7", down:"M6 9l6 6 6-6",
  arrow:"M6 18 18 6M6 6h12v12", close:"M5 5l14 14M5 19 19 5",
  key:"M14 12a5 5 0 1 0-2-2L3 19v2h4v-3h3v-2h2zM17 7h.01",
  time:"M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 6v6l4 2",
  code:"m7 7-5 5 5 5m10-10 5 5-5 5M14 4l-4 16",
  doc:"M5 2h10l4 4v16H5zM14 2v5h5M9 12h6M9 16h4",
  rewrite:"M3 20l1-5L16 3l5 5L9 20zm10-14 5 5M14 20h7",
  compare:"M4 7h16l-4-4M20 17H4l4 4",
  check:"M4 12l5 5L20 6"
};
// 图标只取自上面的本地路径。模型输出、手册和提问统一作为纯文本渲染。
function icon(key) {
  const i = document.createElement("i");
  i.innerHTML = '<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="' + paths[key] + '"/></svg>';
  return i;
}
document.querySelectorAll("[data-icon]").forEach(el => el.replaceChildren(icon(el.dataset.icon).firstChild));
function add(parent, tag, text = "", cls = "") {
  const el = document.createElement(tag);
  el.textContent = text;
  if (cls) el.className = cls;
  parent.append(el);
  return el;
}
function button(parent, label, onClick, symbol) {
  const b = add(parent, "button", label);
  b.type = "button";
  if (symbol) b.prepend(icon(symbol));
  b.onclick = onClick;
  return b;
}
const modes = {basic:"基础 RAG", chat:"高级 RAG"};
const questions = ["SSO 账号登录过期了，怎么处理？","提示登录状态已失效。",
  "那需要重置密码吗？","重新登录还是不行，提示 SSO-401。"];
const examples = [
  ["time","SSO 登录过期", questions[0]], ["code","重新登录报 SSO-401", questions[3]],
  ["key","密码已过期", "SSO 提示密码已过期。"], ["doc","账号有效期已到", "SSO 提示账号有效期已到。"]
];
const titles = {login:"登录状态失效", password:"密码过期", account:"账号续期",
  troubleshooting:"SSO-401 排障", admin:"认证审计"};
const mobile = matchMedia("(max-width:800px)");
let mode = "chat", identity, authorization = "", busy = false, last = {}, selected;
function notice(text = "") {
  $("notice").textContent = text;
  $("notice").hidden = !text;
}
function refreshControls() {
  $("count").textContent = $("question").value.length + " / 300";
  document.querySelectorAll(".chat button, #switch").forEach(b => b.disabled = busy || !identity);
  $("switch").disabled = busy;
  $("send").disabled ||= !$("question").value.trim();
  $("question").readOnly = busy;
  $("guide").textContent = busy ? "正在处理…" : mode === "chat"
    ? "高级 RAG · 可连续追问" : "基础 RAG · 仅检索当前问题";
}
// 首次使用浏览器的 HTTP Basic 登录。切换账号时仅在本页内存中保存认证头。
async function request(path, body, auth = authorization) {
  const headers = {"X-Requested-With":"XMLHttpRequest"};
  if (auth) headers.Authorization = auth;
  const opts = {headers, credentials:"same-origin", cache:"no-store"};
  if (body !== undefined) {
    headers["X-CSRF-TOKEN"] = identity.token;
    headers["Content-Type"] = "application/json";
    opts.method = "POST";
    opts.body = JSON.stringify(body);
  }
  let res;
  try { res = await fetch("/api/sso/" + path, opts); }
  catch { throw Error("连接失败，请检查示例服务是否在运行。"); }
  if (!res.ok) {
    const reason = {400:"请填写 1 至 300 个字符的问题。",401:"账号或密码不正确，请重新登录。",
      403:"会话已过期，请刷新页面或重新登录。"};
    throw Error(reason[res.status] || "请求失败（" + res.status + "），请检查模型接口和检索服务后重试。");
  }
  return res.json();
}
function stage(symbol, title, description) {
  const box = add($("trace"), "section", "", "stage");
  box.append(icon(symbol));
  add(box, "h3", title);
  if (description) add(box, "p", description);
  return box;
}
function row(box, label, value) {
  const el = add(box, "div", "", "row");
  add(el, "span", label);
  add(el, "b", value);
}
function disclosure(parent, label, value) {
  const el = add(parent, "details");
  add(el, "summary", label);
  add(el, "p", value);
  return el;
}
function emptyTrace() {
  $("trace").replaceChildren();
  $("timing").textContent = "等待提问";
  const advanced = mode === "chat";
  const info = add($("trace"), "div", "", "focus");
  add(info, "strong", modes[mode]);
  add(info, "p", advanced ? "结合最近三条提问检索，适合连续排障。" : "直接用当前问题检索，适合单轮问答。");
  if (advanced) stage("rewrite", "查询改写与扩展", "结合历史补全追问，再生成同义问法。");
  stage("search",advanced ? "多路检索" : "向量检索", advanced
    ? (identity?.bm25 ? "Milvus 向量 · ES BM25 · 完整错误码" : "Milvus 向量 · 完整错误码（BM25 已关闭）")
    : "Milvus 最多取 3 篇，相似度阈值 0.48。");
  if (advanced) stage("layers","RRF 融合与重排","按各路名次计分，完整错误码优先。");
  stage("doc","来源引用","发送问题后，可在回答下方查看手册原文。");
}
function inspect(turn, open = false) {
  if (selected) selected.classList.remove("current");
  if (!turn) { emptyTrace(); return; }
  const {question, reply, type, trigger} = turn;
  const t = reply.trace;
  const list = ids => ids?.length ? ids.join("、") : "未命中";
  selected = trigger;
  trigger.classList.add("current");
  $("trace").replaceChildren();
  $("timing").textContent = modes[type] + " · " + t.elapsedMs + " ms";
  const focus = add($("trace"), "div", "", "focus");
  add(focus, "strong", "本轮问题");
  add(focus, "p", question);
  if (type === "chat") {
    const rewrite = stage("rewrite", "查询改写与扩展");
    add(rewrite, "p", t.rewritten || question, "data");
    for (const q of t.queries.slice(1)) add(rewrite, "p", "扩展　" + q);
    const routes = stage("search","多路检索");
    // 多路向量请求会并发完成，按生成顺序展示，避免结果顺序跳动。
    t.queries.forEach((q,i) => row(routes, i ? "向量 · 扩展" : "向量 · 主查询", list(t.vector[q])));
    row(routes, "ES BM25", identity.bm25 ? list(t.bm25) : "已关闭");
    row(routes, t.code || "完整错误码", t.code ? list(t.keywords) : "未提供");
    const scores = Object.entries(t.fused).sort((a,b) => b[1]-a[1]);
    const fusion = stage("layers","RRF 融合与重排");
    if (!scores.length) add(fusion,"p","没有可合并的候选。");
    for (const [id, score] of scores) {
      row(fusion,id,score.toFixed(5));
      const track = add(fusion,"div","","score");
      add(track,"div").style.width = 100 * score / scores[0][1] + "%";
    }
    if (t.code && !t.ranked.length) add(fusion,"p","没有手册完整匹配 " + t.code + "。");
    add(fusion,"p","最终入选　" + list(t.ranked),"data");
  } else {
    const basic = stage("search","Milvus 向量检索","直接检索本轮原话，最多 3 篇，阈值 0.48。");
    add(basic,"p","最终入选　" + list(t.ranked),"data");
  }
  const sources = stage("doc","来源引用");
  if (!reply.sources.length) add(sources,"p","本轮没有可核对的来源。");
  for (const file of reply.sources) add(sources,"p",file,"data");
  const chain = stage("flow","Advisor 调用");
  const steps = type === "chat" ? ["日志","权限","记忆","高级检索"] : ["日志","权限","基础检索"];
  add(chain,"p",steps.join(" → "),"data");
  disclosure(chain, "过滤条件与进出记录", t.filter + "\n\n" + t.events.join(" → ") + "\n\n耗时为整条同步调用链的服务端计时。");
  $("trace").scrollTop = 0;
  if (open && mobile.matches) {
    $("inspect").classList.add("open");
    document.querySelector(".chat").inert = true;
    $("close").focus();
  }
}
function closeTrace() {
  $("inspect").classList.remove("open");
  document.querySelector(".chat").inert = false;
  selected?.focus({preventScroll:true});
}
$("close").onclick = closeTrace;
mobile.addEventListener("change", closeTrace);
document.addEventListener("keydown", e => {
  if (e.key === "Escape" && $("inspect").classList.contains("open")) closeTrace();
});
function choose(type) {
  mode = type;
  document.querySelectorAll("[data-mode]").forEach(b => b.setAttribute("aria-pressed", b.dataset.mode === type));
  $("hint").textContent = type === "chat" ? "选择一个常见问题，或从登录过期开始连续追问。" : "选择一个问题，查看单次向量检索的结果。";
  inspect(last[mode]);
  suggestions();
  refreshControls();
}
function suggestions() {
  $("quick").replaceChildren();
  if (mode === "chat" && last.chat) {
    const i = questions.indexOf(last.chat.question);
    if (i >= 0 && i < 3) button($("quick"), "追问 · " + questions[i+1], () => submit(questions[i+1]));
  }
  if (!$("intro").hidden && identity?.historySize && !last.chat && mode === "chat") {
    button($("quick"), "已保留 " + identity.historySize + " 条历史 · 开始新对话", reset);
  }
}
function clearView() {
  last = {};
  selected = null;
  $("intro").hidden = false;
  $("messages").replaceChildren();
  $("question").value = "";
  notice();
  closeTrace();
  choose(mode);
}
async function reset() {
  if (busy) return;
  busy = true;
  refreshControls();
  try {
    await request("reset", {});
    identity.historySize = 0;
    clearView();
  } catch (err) { notice(err.message); }
  finally { busy = false; refreshControls(); }
}
function showReply(container, turn) {
  const {type, reply, question} = turn;
  const meta = add(container,"div","","meta");
  meta.append(icon("headset"));
  add(meta,"strong","IT 服务台");
  add(meta,"span",modes[type]);
  add(meta,"span",reply.trace.elapsedMs + " ms");
  if (reply.status === "no_evidence") add(meta,"span","资料不足");
  if (reply.status === "invalid_citation") add(meta,"span","引用校验失败");
  const answer = add(container, "p", "", "answer");
  // 文件名和正文只来自服务端校验过的 sources 与 references。
  const sources = add(container,"div","","citations");
  const cited = new Map();
  reply.sources.forEach((file,index) => {
    const id = file.replace(/^sso-/,"").replace(/\.md$/,"");
    const label = "[" + (index+1) + "] " + (titles[id] || id) + " · " + file;
    const details = disclosure(sources, label, reply.trace.references[id] || "未返回原文");
    cited.set(id, {number:index+1, details, file});
  });
  // 保留原来的引用位置。重复引用同一篇手册时，共用编号和原文。
  let from = 0;
  for (const match of reply.answer.matchAll(/\[([^\]]+)\]/g)) {
    const ref = cited.get(match[1]);
    if (!ref) continue;
    answer.append(reply.answer.slice(from, match.index));
    const link = button(answer, "[" + ref.number + "]", () => {
      ref.details.open = true;
      ref.details.querySelector("summary").focus({preventScroll:true});
      ref.details.scrollIntoView({block:"nearest"});
    });
    link.title = "查看 " + ref.file;
    link.setAttribute("aria-label", link.title);
    from = match.index + match[0].length;
  }
  answer.append(reply.answer.slice(from));
  sources.addEventListener("toggle", e => {
    if (e.target.open) e.target.scrollIntoView({block:"nearest"});
  }, true);
  const actions = add(container, "div", "", "turn-actions");
  turn.trigger = button(actions, "检索过程", () => inspect(turn, true), "flow");
  const other = type === "basic" ? "chat" : "basic";
  button(actions, "用" + modes[other] + " 再问", () => { choose(other); submit(question); }, "compare");
}
async function submit(text) {
  const question = text.trim();
  if (!question || busy || !identity) return;
  const type = mode;
  const draft = $("question").value;
  const fromInput = text === draft;
  if (fromInput) $("question").value = "";
  busy = true;
  notice();
  $("intro").hidden = true;
  const container = add($("messages"),"article","","turn");
  add(container,"div",question,"question");
  const pending = add(container,"p","正在检索手册…","meta");
  refreshControls();
  $("scroll").scrollTop = $("scroll").scrollHeight;
  try {
    const reply = await request(type, {question});
    pending.remove();
    const turn = {question, type, reply};
    showReply(container, turn);
    last[type] = turn;
    inspect(turn);
  } catch (err) {
    container.remove();
    $("intro").hidden = $("messages").childElementCount > 0;
    if (fromInput || !draft) $("question").value = question;
    notice(err.message);
  } finally {
    busy = false;
    suggestions();
    refreshControls();
    $("scroll").scrollTop = $("scroll").scrollHeight;
  }
}
async function connect(auth) {
  const data = await request("csrf",undefined,auth);
  if (data.managementOnly) { location.replace("/eval.html"); return; }
  authorization = auth;
  identity = data;
  $("env").textContent = "云端模型";
  $("env").classList.add("ready");
  $("initial").textContent = data.username[0].toUpperCase();
  $("user").textContent = data.username + " · " + (data.role === "ADMIN" ? "管理员" : "普通员工");
  $("switch").setAttribute("aria-label", $("user").textContent + "，切换账号");
  clearView();
}
$("switch").onclick = () => {
  $("who").value = identity?.username === "alice" ? "ops" : "alice";
  $("authError").textContent = "";
  $("identity").showModal();
  $("password").focus();
};
$("login").onsubmit = async e => {
  e.preventDefault();
  const submitButton = e.submitter;
  submitButton.disabled = true;
  $("cancel").disabled = true;
  try {
    const basic = btoa($("who").value + ":" + $("password").value);
    await connect("Basic " + basic);
    $("identity").close();
  } catch (err) { $("authError").textContent = err.message; }
  finally {
    $("password").value = "";
    submitButton.disabled = false;
    $("cancel").disabled = false;
  }
};
$("cancel").onclick = () => $("identity").close();
$("identity").onclose = () => $("password").value = "";
for (const [symbol,label,q] of examples) {
  button($("examples"),label,() => submit(q),symbol).append(icon("arrow"));
}
document.querySelectorAll("[data-mode]").forEach(b => b.onclick = () => choose(b.dataset.mode));
$("ask").onsubmit = e => { e.preventDefault(); submit($("question").value); };
$("question").oninput = refreshControls;
$("question").onkeydown = e => {
  if (e.key === "Enter" && !e.shiftKey && !e.isComposing && e.keyCode !== 229) {
    e.preventDefault();
    $("ask").requestSubmit();
  }
};
$("reset").onclick = reset;
choose("chat");
connect("").catch(err => { $("env").textContent = "未连接"; notice(err.message); });
