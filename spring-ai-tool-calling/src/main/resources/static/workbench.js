'use strict';

const conversation = document.getElementById('conversation');
const composer = document.getElementById('composer');
const input = document.getElementById('message');
const sendButton = document.getElementById('send-button');
const draftTemplate = document.getElementById('draft-template');

async function postJson(path, body) {
    const response = await fetch(path, {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify(body),
        signal: AbortSignal.timeout(90_000)
    });
    if (!response.ok) {
        const messages = {
            400: '请求内容无效，请检查后重试。',
            401: '登录已失效，请刷新页面后重新登录。',
            403: '当前账号没有权限执行这项操作。',
            404: '草稿已失效或不属于当前账号，请重新生成。',
            502: '服务台助手暂时无法回答，请稍后重试。'
        };
        const error = new Error(messages[response.status] ?? '服务暂时不可用，请稍后重试。');
        error.status = response.status;
        throw error;
    }
    return response.json();
}

function errorMessage(error) {
    if (error.name === 'TimeoutError') return '请求超时，请重试。';
    if (error instanceof TypeError || error instanceof SyntaxError) return '未能读取服务响应，请检查服务状态后重试。';
    return error.message;
}

function scrollToLatest() {
    conversation.scrollTop = conversation.scrollHeight;
}

function appendMessage(role, content) {
    const article = document.createElement('article');
    article.classList.add('message', role);
    const heading = document.createElement('h2');
    heading.textContent = role === 'user' ? '你' : '服务台助手';
    const text = document.createElement('p');
    text.textContent = content;
    article.append(heading, text);
    conversation.append(article);
    scrollToLatest();
    return { article, text };
}

function fillComposer(message) {
    input.value = message;
    input.setCustomValidity('');
    input.focus();
}

function appendDraft(message, draft) {
    const card = draftTemplate.content.firstElementChild.cloneNode(true);
    const confirm = card.querySelector('[data-confirm]');
    const lookup = card.querySelector('[data-lookup]');
    const feedback = card.querySelector('[data-confirm-feedback]');
    const status = card.querySelector('[data-draft-status]');
    const question = card.querySelector('[data-draft-question]');
    card.querySelector('[data-draft-title]').textContent = draft.title;
    card.querySelector('[data-draft-description]').textContent = draft.description;
    message.append(card);

    confirm.addEventListener('click', async () => {
        if (confirm.disabled) return;

        confirm.disabled = true;
        confirm.textContent = '提交中…';
        feedback.textContent = '';
        feedback.classList.remove('error');
        try {
            const path = 'api/ticket-drafts/' + encodeURIComponent(draft.draftId) + '/confirm';
            const ticket = await postJson(path, { confirmed: true });
            if (!ticket.ticketNo) throw new Error('未收到工单编号，请重试确认以核对结果。');

            status.textContent = ticket.status || '已提交';
            question.textContent = '工单已创建，编号 ' + ticket.ticketNo + '。';
            confirm.textContent = '已提交';
            lookup.hidden = false;
            lookup.addEventListener('click', () => {
                fillComposer('请查一下工单 ' + ticket.ticketNo + ' 的处理进度。');
                if (!sendButton.disabled) composer.requestSubmit();
            });
        } catch (error) {
            const expired = error.status === 404;
            confirm.textContent = expired ? '草稿已失效' : '确认提交';
            confirm.disabled = expired;
            feedback.textContent = errorMessage(error);
            feedback.classList.add('error');
        }
    });
}

composer.addEventListener('submit', async event => {
    event.preventDefault();
    if (sendButton.disabled) return;

    const question = input.value.trim();
    if (!question) {
        input.setCustomValidity('请输入要发给服务台助手的消息。');
        input.reportValidity();
        return;
    }

    appendMessage('user', question);
    const { article, text } = appendMessage('assistant', '正在处理…');
    input.value = '';
    sendButton.disabled = true;

    try {
        const { answer, draft } = await postJson('api/chat', { message: question });
        text.textContent = answer;
        if (draft?.draftId) appendDraft(article, draft);
    } catch (error) {
        text.textContent = errorMessage(error);
        text.classList.add('error');
        if (!input.value) input.value = question;
    } finally {
        sendButton.disabled = false;
        scrollToLatest();
    }
});

input.addEventListener('input', () => input.setCustomValidity(''));

for (const button of document.querySelectorAll('[data-prompt]')) {
    button.addEventListener('click', () => fillComposer(button.dataset.prompt));
}

document.getElementById('draft-example').addEventListener('click', () => {
    fillComposer('请帮我建一个 IT 工单。\n故障标题：VPN 认证失败\n故障描述：Windows 11 连接公司 VPN 时提示认证失败，重新连接后仍无法登录。');
});
