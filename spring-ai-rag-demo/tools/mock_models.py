"""第 6 篇固定测试数据，仅对示例问句返回预设答案，不具备语义理解能力。"""
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


def vector(text):
    # 四个分量已经组成单位向量，补零到 1024 维以匹配教学集合。
    if "Mac 更新后若 VPN" in text:
        head = [0.96, 0.28, 0, 0]
    elif "收到开通通知后" in text:
        head = [0.60, 0, 0.80, 0]
    elif "直属主管审批后" in text:
        head = [0.28, 0, 0, 0.96]
    elif "认证失败" in text:
        head = [1, 0, 0, 0]
    else:
        return [0.0] * 4 + [1.0] + [0.0] * 1019
    return head + [0.0] * 1020


class Handler(BaseHTTPRequestHandler):
    def request_body(self):
        if self.headers.get("Transfer-Encoding", "").lower() == "chunked":
            parts = []
            while True:
                size = int(self.rfile.readline().split(b";", 1)[0].strip(), 16)
                if not size:
                    self.rfile.readline()
                    return b"".join(parts)
                parts.append(self.rfile.read(size))
                assert self.rfile.read(2) == b"\r\n"
        return self.rfile.read(int(self.headers["Content-Length"]))

    def do_POST(self):
        body = json.loads(self.request_body())
        print(self.path, body.get("model"), flush=True)
        if self.path == "/compatible-mode/v1/embeddings":
            assert self.headers.get('Authorization') == 'Bearer embedding-test'
            assert body["model"] == "text-embedding-v4", body["model"]
            assert body["dimensions"] == 1024 and body["encoding_format"] == "float", body.keys()
            inputs = body["input"]
            if isinstance(inputs, str):
                inputs = [inputs]
            assert 1 <= len(inputs) <= 10
            result = {"model": "text-embedding-v4", "object": "list",
                      "usage": {"prompt_tokens": 50, "total_tokens": 50},
                      "data": [{"object": "embedding", "index": i, "embedding": vector(text)}
                               for i, text in enumerate(inputs)]}
            print("embedding", len(inputs), flush=True)
        elif self.path == "/chat/completions":
            assert self.headers.get('Authorization') == 'Bearer deepseek-test'
            assert body["model"] == "deepseek-flash", body["model"]
            prompt = "\n".join(message["content"] for message in body["messages"])
            if "参考资料：" not in prompt:
                answer = "先检查网络，再重启 VPN 客户端。如果仍然失败，请联系管理员。"
            elif "回退到哪个" in prompt or not ("先查什么" in prompt and "账号会被临时锁定十五分钟" in prompt):
                answer = "NO_EVIDENCE"
            else:
                answer = "先确认 VPN 客户端使用的是企业账号，再检查手机上是否有待处理的多因素认证通知。[S1] 若仍然连不上，请在工单中填写客户端错误码、发生时间和设备类型，不要附密码或验证码。[S1]"
            result = {
                "id": "chatcmpl-rag-smoke", "object": "chat.completion", "created": 1798450000,
                "model": "deepseek-flash",
                "choices": [{"index": 0, "message": {"role": "assistant", "content": answer},
                             "finish_reason": "stop"}],
                "usage": {"prompt_tokens": 150, "completion_tokens": 20, "total_tokens": 170},
            }
            print("chat response", flush=True)
        else:
            self.send_error(404)
            return
        if body.get("stream"):
            self.send_response(200)
            self.send_header("Content-Type","text/event-stream;charset=UTF-8")
            self.end_headers()
            for i,part in enumerate([answer[:20], answer[20:55], answer[55:], ""]):
                result["object"]="chat.completion.chunk"
                result["choices"]=[{"index":0,"delta":{"role":"assistant","content":part},"finish_reason":"stop" if i==3 else None}]
                self.wfile.write(("data: "+json.dumps(result,ensure_ascii=False)+"\n\n").encode())
                self.wfile.flush()
            self.wfile.write(b"data: [DONE]\n\n")
            return
        encoded = json.dumps(result, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(encoded)))
        self.end_headers()
        self.wfile.write(encoded)


if __name__ == "__main__":
    print("固定测试接口已启动，监听 127.0.0.1:18446", flush=True)
    ThreadingHTTPServer(("127.0.0.1", 18446), Handler).serve_forever()
