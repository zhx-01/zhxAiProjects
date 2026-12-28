function parseEvent(frame) {
    let name = 'message';
    const data = [];
    for (const line of frame.split(/\r?\n/)) {
        if (line.startsWith('event:')) {
            name = line.slice(6).trim();
        } else if (line.startsWith('data:')) {
            data.push(line.slice(5).replace(/^ /, ''));
        }
    }
    return { name, data: data.join('\n') };
}

export async function readRagStream(response, onDelta) {
    if (!response.body || !response.headers.get('Content-Type')?.startsWith('text/event-stream')) {
        throw new Error('服务没有返回流式响应。');
    }

    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let pending = '';
    let sources;
    try {
        while (true) {
            const { value, done } = await reader.read();
            if (done) throw new Error('流式回复提前中断，请重试。');
            pending += value;

            // A network chunk can end inside either the event separator or a JSON field.
            let separator;
            while ((separator = /\r?\n\r?\n/.exec(pending))) {
                const { name, data } = parseEvent(pending.slice(0, separator.index));
                pending = pending.slice(separator.index + separator[0].length);
                switch (name) {
                    case 'delta': {
                        const { text } = JSON.parse(data);
                        if (typeof text === 'string') onDelta(text);
                        break;
                    }
                    case 'sources':
                        sources = JSON.parse(data);
                        break;
                    case 'done':
                        if (!Array.isArray(sources)) throw new Error('回复缺少来源结果，请重试。');
                        return { ...JSON.parse(data), sources };
                    case 'error': {
                        const { message } = JSON.parse(data);
                        throw new Error(message || '问答中断，请重试。');
                    }
                }
            }
        }
    } finally {
        await reader.cancel().catch(() => {});
        reader.releaseLock();
    }
}
