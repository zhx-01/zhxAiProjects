'use strict';

const profiles = {
    triage: { title: '报障受理', description: '确认故障现象和影响范围', example: '电脑开机后停在登录界面' },
    network: { title: '网络排障', description: '办公网络与 VPN 故障排查', example: 'VPN 连上后无法访问内网' },
    account: { title: '账号支持', description: '登录失败与账号锁定', example: '公司邮箱提示账号已锁定' },
    prompt: { title: '提示词对照', description: '试用零样本和单样本提示词', example: '公司的 Wi-Fi 一直掉线' }
};

const conversation = document.getElementById('conversation');
const welcome = document.getElementById('welcome');
const composer = document.getElementById('composer');
const input = document.getElementById('message');
const send = document.getElementById('send');
const sendLabel = document.getElementById('send-label');
const example = document.getElementById('example');
const status = document.getElementById('chat-status');
const roleButtons = document.querySelectorAll('[data-role]');
let selectedRole = 'network';

for (const button of roleButtons) {
    button.addEventListener('click', () => {
        selectedRole = button.dataset.role;
        const profile = profiles[selectedRole];
        for (const roleButton of roleButtons) {
            roleButton.setAttribute('aria-pressed', String(roleButton === button));
        }
        document.getElementById('chat-title').textContent = profile.title;
        document.getElementById('chat-description').textContent = profile.description;
        document.getElementById('prompt-settings').hidden = selectedRole !== 'prompt';
        document.getElementById('example-text').textContent = profile.example;
        example.setAttribute('aria-label', `填入示例问题：${profile.example}`);
    });
}

example.addEventListener('click', () => {
    input.value = profiles[selectedRole].example;
    input.setCustomValidity('');
    input.focus();
});

input.addEventListener('input', () => input.setCustomValidity(''));

composer.addEventListener('submit', async event => {
    event.preventDefault();
    if (send.disabled) {
        return;
    }
    const question = input.value.trim();
    if (!question) {
        input.setCustomValidity('请输入你遇到的问题。');
        input.reportValidity();
        return;
    }

    const mode = document.querySelector('input[name="mode"]:checked').value;
    const version = document.querySelector('input[name="version"]:checked').value;
    const isStream = mode === 'stream';
    const payload = { message: question };
    if (selectedRole === 'prompt') {
        payload.promptVersion = version;
    } else {
        payload.role = selectedRole;
    }

    welcome.hidden = true;
    appendQuestion(question);
    const title = selectedRole === 'prompt' ? `提示词 ${version}` : `${profiles[selectedRole].title}助手`;
    const { reply, text } = appendReply(title);
    input.value = '';
    send.disabled = true;
    sendLabel.textContent = '发送中';
    status.textContent = '正在等待回复。';
    conversation.scrollTop = conversation.scrollHeight;

    try {
        const response = await fetch(isStream ? 'api/chat/stream' : 'api/chat', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
                Accept: isStream ? 'text/event-stream' : 'application/json'
            },
            body: JSON.stringify(payload),
            signal: AbortSignal.timeout(95_000)
        });
        if (!response.ok) {
            const message = response.status === 400 ? '请求内容无效，请检查问题后重试。' : '暂时无法获得回复，请稍后重试。';
            throw new Error(message);
        }

        const appendText = chunk => {
            const nearBottom = conversation.scrollHeight - conversation.scrollTop - conversation.clientHeight < 24;
            text.append(chunk);
            if (nearBottom) {
                conversation.scrollTop = conversation.scrollHeight;
            }
        };
        if (isStream) {
            await readReplyStream(response, appendText);
        } else {
            const { answer } = await response.json();
            if (typeof answer !== 'string' || !answer.trim()) {
                throw new Error('回复为空，请重试。');
            }
            appendText(answer);
        }
        status.textContent = '回复已完成。';
    } catch (error) {
        const notice = document.createElement('p');
        notice.className = 'message-error';
        notice.setAttribute('role', 'alert');
        if (error.name === 'TimeoutError') {
            notice.textContent = '请求超时，请重试。';
        } else if (error instanceof TypeError || error instanceof SyntaxError) {
            notice.textContent = '未能读取回复，请检查服务是否已启动，然后重试。';
        } else {
            notice.textContent = error.message;
        }
        reply.append(notice);
        if (!input.value) {
            input.value = question;
        }
        status.textContent = '';
        conversation.scrollTop = conversation.scrollHeight;
    } finally {
        send.disabled = false;
        sendLabel.textContent = '发送';
    }
});

function appendQuestion(question) {
    const message = document.createElement('div');
    message.className = 'message message-user';
    const text = document.createElement('p');
    text.className = 'message-text';
    text.textContent = question;
    message.append(text);
    conversation.append(message);
}

function appendReply(title) {
    const reply = document.createElement('div');
    reply.className = 'message message-assistant';
    const header = document.createElement('div');
    header.className = 'message-header';
    const mark = document.createElement('span');
    mark.className = 'assistant-mark';
    mark.setAttribute('aria-hidden', 'true');
    mark.textContent = 'IT';
    const speaker = document.createElement('strong');
    speaker.textContent = title;
    const text = document.createElement('p');
    text.className = 'message-text';
    header.append(mark, speaker);
    reply.append(header, text);
    conversation.append(reply);
    return { reply, text };
}

async function readReplyStream(response, appendText) {
    if (!response.body || !response.headers.get('Content-Type')?.startsWith('text/event-stream')) {
        throw new Error('未收到流式回复，请重试。');
    }
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = '';
    let event = '';
    let data = [];

    try {
        while (true) {
            const { value, done } = await reader.read();
            if (done) {
                throw new Error('流式回复提前结束，请重试。');
            }
            buffer += value;

            // A network chunk can end anywhere, including inside a line or between CR and LF.
            let newline;
            while ((newline = buffer.indexOf('\n')) !== -1) {
                const line = buffer.slice(0, newline).replace(/\r$/, '');
                buffer = buffer.slice(newline + 1);

                if (line.startsWith('event:')) {
                    event = line.slice(6).trim();
                } else if (line.startsWith('data:')) {
                    data.push(line.slice(5).replace(/^ /, ''));
                } else if (line === '') {
                    if (event === 'done') {
                        return;
                    }
                    if (event === 'chat-error') {
                        throw new Error('模型调用失败，请稍后重试。');
                    }
                    if (event === 'delta' && data.length) {
                        const chunk = JSON.parse(data.join('\n')).text;
                        if (typeof chunk === 'string') {
                            appendText(chunk);
                        }
                    }
                    event = '';
                    data = [];
                }
            }
        }
    } finally {
        await reader.cancel().catch(() => {});
        reader.releaseLock();
    }
}
