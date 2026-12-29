"""用同一个 Cookie 追问。传入 --check 仅用于固定数据模式。"""
import base64, json, os, sys
from http.cookiejar import CookieJar
from urllib.request import build_opener, HTTPCookieProcessor, Request

BASE = "http://127.0.0.1:" + os.getenv("SERVER_PORT", "8087") + "/api/sso/"
QUESTIONS = ["SSO 账号登录过期了，怎么处理？", "提示登录状态已失效。",
             "那需要重置密码吗？", "重新登录还是不行，提示 SSO-401。"]

class Session:
    def __init__(self, user="alice"):
        # 同一实例复用 Cookie，让服务端能找到前几轮提问。
        self.http = build_opener(HTTPCookieProcessor(CookieJar()))
        auth = base64.b64encode(f"{user}:demo-{user}".encode()).decode()
        self.headers = {"Authorization": "Basic " + auth, "Content-Type": "application/json"}
        # 先取会话对应的 CSRF 令牌，之后每次 POST 都带上它。
        with self.http.open(Request(BASE+"csrf", headers=self.headers),timeout=20) as r:
            self.headers["X-CSRF-TOKEN"] = json.load(r)["token"]

    def ask(self, text, endpoint="chat"):
        data = json.dumps({"question": text},ensure_ascii=False).encode()
        with self.http.open(Request(BASE+endpoint, data, self.headers), timeout=120) as r:
            return json.load(r)

def run():
    alice = Session()
    # 基础接口只问第三句，再用高级接口在同一会话中按顺序问四句。
    out = {"basic": alice.ask(QUESTIONS[2], "basic")}
    for i, q in enumerate(QUESTIONS, 1):
        out[str(i)] = alice.ask(q)
    # 边界场景分别新建会话，避免前面的登录状态影响判断。
    for key, user, text in [
        ("employee", "alice", "管理员如何核对 SSO-900？"),
        ("admin", "ops", "管理员如何核对 SSO-900？"),
        ("retired", "ops", "SSO-099 怎么处理？"),
        ("unknown", "alice", "SSO 支持指纹登录吗？"),
        ("password", "alice", "SSO 提示密码已过期。"),
        ("account", "alice", "SSO 提示账号有效期已到。")]:
        out[key] = Session(user).ask(text)
    print(json.dumps(out, ensure_ascii=False, indent=2),flush=True)
    if "--check" in sys.argv:
        assert out["basic"]["trace"]["ranked"] == ["password"]
        assert out["1"]["answer"].startswith("请确认")
        assert out["2"]["sources"] == out["3"]["sources"] == ["sso-login.md"]
        assert out["4"]["sources"] == ["sso-troubleshooting.md"]
        assert out["4"]["trace"]["ranked"] == ["troubleshooting","login"]
        # 第四轮的两条向量查询都漏掉了排障手册，检查 BM25 是否独立找回。
        fourth = out["4"]["trace"]
        assert all("troubleshooting" not in ids for ids in fourth["vector"].values())
        assert fourth["keywords"] == ["troubleshooting"]
        if "--no-bm25" in sys.argv:
            assert all(not row["trace"]["bm25"] for row in out.values())
        else:
            assert fourth["bm25"] == ["troubleshooting"]
            assert abs(fourth["fused"]["troubleshooting"] - 2/61) < 1e-9
            assert "admin" not in out["employee"]["trace"]["bm25"]
            assert "admin" in out["admin"]["trace"]["bm25"]
            assert "login-old" not in out["retired"]["trace"]["bm25"]
        assert out["admin"]["sources"] == ["sso-admin.md"]
        for k in ("employee","retired","unknown"):
            assert out[k]["status"] == "no_evidence" and not out[k]["sources"]
            assert not out[k]["trace"]["ranked"] and not out[k]["trace"]["keywords"]
        assert out["password"]["sources"] == ["sso-password.md"]
        assert out["account"]["sources"] == ["sso-account.md"]

if __name__ == "__main__":
    run()
