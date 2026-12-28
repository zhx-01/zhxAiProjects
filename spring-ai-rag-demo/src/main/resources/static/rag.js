import { readRagStream } from './rag-stream.js';

const byId = id => document.getElementById(id);
const questionForm = byId('question-form');
const questionInput = byId('question');
const askButton = byId('ask-button');
const answerStatus = byId('answer-status');
const answerEmpty = byId('answer-empty');
const answerDraft = byId('answer-draft');
const answerText = byId('answer-text');
const sources = byId('sources');
const sourcesEmpty = byId('sources-empty');
const uploadForm = byId('upload-form');
const fileInput = byId('file');
const uploadButton = byId('upload-button');
const uploadFeedback = byId('upload-feedback');
const recentDocument = byId('recent-document');
const deleteButton = byId('delete-button');
const deleteDialog = byId('delete-dialog');

const questions = {
    auth: 'Mac 更新后 VPN 连不上，影响今晚值班。在家用 Wi-Fi，提示认证失败。先查什么？还连不上，工单要附什么？',
    gap: 'Mac 更新后 VPN 提示认证失败，公司指定回退到哪个 macOS 版本？'
};
let uploadedDocument;

async function request(path, options) {
    const response = await fetch(path, { ...options, signal: AbortSignal.timeout(90_000) });
    if (!response.ok) {
        const descriptions = {
            400: '请求内容有误，请检查输入后重试。',
            413: '文件超过 256 KB，请缩小后再上传。'
        };
        throw new Error(descriptions[response.status] || '请求失败，请检查应用、Milvus 和模型服务。');
    }
    return response;
}

function errorText(error) {
    if (error.name === 'TimeoutError') return '请求超时，请重试。';
    if (error instanceof TypeError || error instanceof SyntaxError) return '未能读取服务响应，请检查服务后重试。';
    return error.message;
}

function answerState(state, message) {
    answerStatus.dataset.state = state;
    answerStatus.textContent = message;
}

function renderSources(items) {
    const references = new Map();
    sources.replaceChildren();
    sourcesEmpty.hidden = items.length > 0;
    byId('source-count').textContent = items.length ? items.length + ' 条' : '';

    for (const item of items) {
        const card = document.createElement('details');
        card.className = 'source-card';
        const summary = document.createElement('summary');
        const label = document.createElement('span');
        label.className = 'reference-id';
        label.textContent = '[' + item.ref + ']';
        summary.append(label, item.section || item.fileName);

        const meta = document.createElement('p');
        meta.className = 'source-metadata muted';
        const file = document.createElement('span');
        file.textContent = item.fileName;
        meta.append(file);
        if (Number.isFinite(item.score)) {
            const score = document.createElement('span');
            score.textContent = '相似度 ' + item.score.toFixed(3);
            meta.append(score);
        }

        const excerpt = document.createElement('p');
        excerpt.className = 'source-text';
        excerpt.textContent = item.content;
        card.append(summary, meta, excerpt);
        sources.append(card);
        references.set(item.ref, { card, summary });
    }
    return references;
}

function renderAnswer(answer, references) {
    answerText.replaceChildren();
    let offset = 0;
    for (const match of answer.matchAll(/\[(S[0-9]+)\]/g)) {
        const source = references.get(match[1]);
        if (!source) continue;

        answerText.append(answer.slice(offset, match.index));
        const citation = document.createElement('button');
        citation.type = 'button';
        citation.className = 'citation';
        citation.textContent = match[0];
        citation.setAttribute('aria-label', '查看引用 ' + match[1]);
        citation.addEventListener('click', () => {
            source.card.open = true;
            source.card.scrollIntoView({ block: 'nearest' });
            source.summary.focus({ preventScroll: true });
        });
        answerText.append(citation);
        offset = match.index + match[0].length;
    }
    answerText.append(answer.slice(offset));
    answerText.hidden = false;
}

for (const button of document.querySelectorAll('[data-example]')) {
    button.addEventListener('click', () => {
        questionInput.value = questions[button.dataset.example];
        questionInput.setCustomValidity('');
        questionInput.focus();
    });
}
questionInput.addEventListener('input', () => questionInput.setCustomValidity(''));

questionForm.addEventListener('submit', async event => {
    event.preventDefault();
    if (askButton.disabled) return;

    const question = questionInput.value.trim();
    if (!question) {
        questionInput.setCustomValidity('请输入问题。');
        questionInput.reportValidity();
        return;
    }

    const streaming = questionForm.elements.mode.value === 'stream';
    askButton.disabled = true;
    answerEmpty.hidden = true;
    answerText.hidden = true;
    answerDraft.hidden = true;
    answerDraft.textContent = '';
    sourcesEmpty.textContent = '正在等待本次问答的引用。';
    renderSources([]);
    answerState('pending', '正在检索手册…');

    try {
        const response = await request(streaming ? 'api/rag/chat/stream' : 'api/rag/chat', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
                Accept: streaming ? 'text/event-stream' : 'application/json'
            },
            body: JSON.stringify({ question, category: 'vpn' })
        });
        const result = streaming ? await readRagStream(response, text => {
            if (answerDraft.hidden) {
                answerDraft.hidden = false;
                answerState('unverified', '流式草稿，待核验');
            }
            answerDraft.append(text);
        }) : await response.json();

        if (!['answered', 'no_evidence'].includes(result.status) || typeof result.answer !== 'string'
                || !Array.isArray(result.sources) || (result.status === 'answered' && !result.sources.length)) {
            throw new Error('服务返回了不完整的回答，请重试。');
        }
        const answered = result.status === 'answered';
        sourcesEmpty.textContent = '本次问答没有可引用的片段。';
        const references = renderSources(answered ? result.sources : []);
        renderAnswer(result.answer, references);
        answerState('complete', answered ? '已返回解答' : '资料不足');
    } catch (error) {
        answerState('error', errorText(error));
        sourcesEmpty.textContent = '本次问答没有生成引用来源。';
    } finally {
        answerDraft.hidden = true;
        answerDraft.replaceChildren();
        askButton.disabled = false;
    }
});

function uploadStatus(message, error = false) {
    uploadFeedback.textContent = message;
    uploadFeedback.toggleAttribute('data-error', error);
}

function documentBusy(busy) {
    uploadButton.disabled = busy;
    deleteButton.disabled = busy;
}

uploadForm.addEventListener('submit', async event => {
    event.preventDefault();
    if (uploadButton.disabled) return;

    const file = fileInput.files[0];
    if (!file || file.size === 0 || !/^[a-z0-9-]{1,60}\.md$/.test(file.name)) {
        uploadStatus('请选择非空的 Markdown 文件。文件名仅用小写字母、数字和连字符。', true);
        return;
    }
    if (file.size > 256 * 1024) {
        uploadStatus('文件超过 256 KB，请缩小后再上传。', true);
        return;
    }

    const form = new FormData(uploadForm);
    form.set('category', 'vpn');
    documentBusy(true);
    uploadStatus('正在切分并索引手册…');
    try {
        const response = await request('api/knowledge/documents', { method: 'POST', body: form });
        const uploaded = await response.json();
        if (uploaded.status !== 'indexed' || !uploaded.documentId) {
            throw new Error('未收到索引成功的结果，请重试。');
        }
        uploadedDocument = uploaded;
        byId('document-name').textContent = uploaded.fileName;
        byId('document-chunks').textContent = uploaded.chunkCount + ' 个片段';
        recentDocument.hidden = false;
        fileInput.value = '';
        uploadStatus('手册已索引。');
    } catch (error) {
        uploadStatus(errorText(error), true);
    } finally {
        documentBusy(false);
    }
});

deleteButton.addEventListener('click', () => {
    byId('delete-description').textContent = '删除「' + uploadedDocument.fileName + '」后，其中的片段将无法被检索。';
    deleteDialog.returnValue = '';
    deleteDialog.showModal();
});

deleteDialog.addEventListener('close', async () => {
    if (deleteDialog.returnValue !== 'delete' || !uploadedDocument) return;

    documentBusy(true);
    uploadStatus('正在删除手册…');
    try {
        await request('api/knowledge/documents/' + encodeURIComponent(uploadedDocument.documentId), { method: 'DELETE' });
        uploadStatus('已删除手册的索引片段。');
        uploadedDocument = undefined;
        recentDocument.hidden = true;
    } catch (error) {
        uploadStatus(errorText(error), true);
    } finally {
        documentBusy(false);
    }
});
