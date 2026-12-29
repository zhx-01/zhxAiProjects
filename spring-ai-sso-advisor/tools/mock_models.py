"""第 7 篇固定接口。仅为示例问句提供预设输出，不具备语义理解能力。"""
import json, re, math
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

def vector(text):
    # 六篇手册分别占一个坐标轴。查询向量归一化后，各坐标就是对应的余弦相似度。
    ids = ["login","password","account","troubleshooting","admin","login-old"]
    tag = re.search(r"\[([a-z-]+)\]",text)
    if tag and tag[1] in ids:
        head = [float(x == tag[1]) for x in ids]
    elif "SSO-900" in text: head = [0,0,0,0,1]
    elif "SSO-099" in text: head = [0,0,0,0,0,1]
    # 故意给排障手册较低的相似度，方便观察精确匹配如何找回它。
    elif "SSO-401" in text: head = [.84,.54,0,.1]
    elif "指纹" in text: head = [0]*6+[1]
    elif "有效期已到" in text: head = [0,0,1]
    elif "已失效" in text or "会话失效" in text: head = [.88,.5]
    elif "密码" in text: head = [0,1]
    elif "过期" in text: head = [.61,.52,.59]
    else: head = [0]*6+[1]
    length = math.sqrt(sum(x*x for x in head))
    return [x/length for x in head]+[0.0]*(1024-len(head))

def respond(prompt):
    # 按各阶段的提示词前缀分发固定样例，便于核对每一步的输入与输出。
    current = prompt.split("当前：")[-1].strip()
    if "规范问法。" in prompt:
        return current.replace("过期了，怎么处理？","过期，如何处理？")
    if "补全追问。" in prompt:
        if "SSO-401" in current: return "SSO 重新登录仍提示 SSO-401，怎么办？"
        if "重置密码" in current and "已失效" in prompt:
            return "SSO 提示登录状态已失效，需要重置密码吗？"
        if "已失效" in current: return "SSO 提示登录状态已失效，如何恢复？"
        return current
    if "扩展问法。" in prompt:
        if "SSO-401" in current: return "统一认证再次登录报 SSO-401 如何处理？"
        if "登录状态已失效" in current: return current.replace("登录状态已失效","会话失效")
        return "统一认证："+current
    q = prompt.split("问题：")[-1].split("资料：")[0].strip()
    if "SSO-900" in q and "[admin]" in prompt:
        return "按工单时间和业务系统名称核对认证审计记录，记录处理结果。[admin]"
    if "SSO-401" in q and "[troubleshooting]" in prompt:
        return "请向 IT 服务台提交工单，写明业务系统名称、发生时间和 SSO-401。不要附密码或验证码。[troubleshooting]"
    if "已失效" in q and "[login]" in prompt:
        if "重置密码" in q: return "不需要。你看到的是登录状态失效，重新登录即可。[login]"
        return "关闭原业务页，从公司统一登录入口重新登录，再打开原系统。[login]"
    if "登录过期" in q and "[login]" in prompt:
        return "请确认页面原文，是“登录状态已失效”，还是“账号有效期已到”？[login][account]"
    if "有效期已到" in q and "[account]" in prompt:
        return "请部门负责人在账号管理平台提交续期申请。[account]"
    if "密码" in q and "[password]" in prompt:
        return "只有页面明确提示密码已过期，才按登录页指引修改密码。[password]"
    return "NO_EVIDENCE"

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
            answer = respond(prompt)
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
        encoded = json.dumps(result, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(encoded)))
        self.end_headers()
        self.wfile.write(encoded)


if __name__ == "__main__":
    print("固定测试接口已启动，监听 127.0.0.1:18447", flush=True)
    ThreadingHTTPServer(("127.0.0.1", 18447), Handler).serve_forever()
