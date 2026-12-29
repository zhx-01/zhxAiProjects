package com.example.itdesk.sso;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.*;
import org.springframework.stereotype.Service;
import static com.example.itdesk.sso.Eval.*;

@Service
class Workbench {
    record Dataset(int version, List<Case> items) {}
    record Start(String name, int version, List<String> ids, int rounds) {}
    record Task(String id, String name, int version, int rounds, List<String> ids, long started,
                String state, int done, int total, String message, long finished,
                Map<String,Map<String,String>> metrics, List<String> alerts) {
        Task update(String status, int count, String text,
                    Map<String,Map<String,String>> stats, List<String> failures) {
            long end = status.equals("running") ? 0 : System.currentTimeMillis();
            return new Task(id,name,version,rounds,ids,started,status,count,total,text,end,stats,failures);
        }
    }
    interface Runner { Row run(Case sample,String mode,int round); }
    private final Path root;
    private final Runner runner;
    private final boolean enabled;
    private final Map<String,Task> tasks = new LinkedHashMap<>();
    private Dataset data;
    private String active;
    private volatile boolean stop;

    @Autowired Workbench(Optional<Desk> desk, ModelCalls calls, @Value("${eval.directory:data/eval}") String path,
                         @Value("${sso.es.enabled:true}") boolean enabled) {
        this(Path.of(path), desk.map(service -> (Runner) (sample,mode,round) ->
            Eval.runOne(service,calls,sample,mode,round)).orElse(null), enabled);
    }

    Workbench(Path root, Runner runner, boolean enabled) {
        this.root = root; this.runner = runner; this.enabled = enabled;
        try {
            Files.createDirectories(root);
            var file = root.resolve("dataset.json");
            data = Files.exists(file) ? JSON.readValue(file.toFile(), Dataset.class) : new Dataset(1, cases());
            try (var paths = Files.list(root)) {
                for (Path dir : paths.filter(Files::isDirectory).toList()) {
                    var meta = dir.resolve("task.json");
                    if (!Files.isRegularFile(meta)) continue;
                    var t = JSON.readValue(meta.toFile(), Task.class);
                    if (!dir.getFileName().toString().equals(t.id())) continue;
                    if (t.state().equals("running"))
                        t = t.update("error",t.done(),"应用已重启，请重新评测",Map.of(),List.of());
                    put(t);
                }
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalArgumentException(reason);
    }
    private static void write(Path file, Object value) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName()+".tmp");
        Files.writeString(tmp,JSON.writeValueAsString(value));
        Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    private synchronized void put(Task t) throws IOException {
        write(root.resolve(t.id()).resolve("task.json"),t);
        tasks.put(t.id(),t);
    }
    synchronized Dataset dataset() { return data; }
    synchronized Dataset save(Dataset body) throws IOException {
        require(body.version()==data.version(),"题集已更新，请刷新后重新编辑");
        var items = body.items();
        require(items!=null && !items.isEmpty() && items.size()<=100,"题集需包含 1 至 100 道题");
        var unique = new HashSet<String>();
        for (Case c : items) {
            require(c!=null && c.id()!=null && c.id().matches("Q[0-9]{2,5}") && unique.add(c.id()),"题号需唯一，例如 Q01");
            require("alice".equals(c.user()) || "ops".equals(c.user()),"请选择有效身份");
            require(c.question()!=null && !c.question().isBlank() && c.question().length()<=300,"问题需为 1 至 300 字");
            require(c.expected()!=null && !c.expected().isBlank() && c.expected().length()<=800,"请填写参考答案，最多 800 字");
            require(c.docs()!=null && c.docs().size()<=2,"每题最多选两篇依据");
            var allowed=new HashSet<>(List.of("login","password","account","troubleshooting"));
            if (c.scope()==Scope.ADMIN) allowed.add("admin");
            require(allowed.containsAll(c.docs()),"目标手册超出当前身份权限");
            require(c.history()!=null && c.history().size()<=3 && c.history().stream().allMatch(x->x!=null && !x.isBlank() && x.length()<=300),"历史最多三条，每条 1 至 300 字");
            require(c.must()!=null && c.forbid()!=null && (c.docs().isEmpty()==c.must().isEmpty()),"回答题必须填写必需要点，拒答题请留空");
            for (var rules : List.of(c.must(),c.forbid())) {
                require(rules.size()<=12,"每类规则最多 12 条");
                for (String rule : rules) {
                    require(rule!=null && !rule.isBlank() && rule.length()<=160,"每条规则需为 1 至 160 字");
                    try { Pattern.compile(rule); }
                    catch (IllegalArgumentException e) { throw new IllegalArgumentException(c.id()+" 的正则表达式无效"); }
                }
            }
        }
        var next = new Dataset(data.version()+1,List.copyOf(items));
        write(root.resolve("dataset.json"),next);
        return data = next;
    }
    synchronized List<Task> list() {
        return tasks.values().stream().sorted(Comparator.comparingLong(Task::started).reversed()).toList();
    }
    synchronized Task get(String id) {
        require(tasks.containsKey(id),"找不到评测记录");
        return tasks.get(id);
    }
    synchronized Task start(Start input) throws IOException {
        require(runner!=null,"当前为管理模式，请配置模型和检索服务后以完整模式重启");
        require(enabled,"评测需要 Elasticsearch，请启用 SSO_BM25_ENABLED");
        require(active==null,"已有任务运行中，请等它完成");
        require(input.version()==data.version(),"题集已更新，请刷新后重试");
        require(input.name()!=null && !input.name().isBlank() && input.name().length()<=60,"任务名称需为 1 至 60 字");
        require(input.rounds()>=1 && input.rounds()<=5,"轮次应为 1 至 5");
        require(input.ids()!=null && !input.ids().isEmpty(),"请至少选一道题");
        var chosen=data.items().stream().filter(c->input.ids().contains(c.id())).toList();
        require(chosen.size()==input.ids().size(),"题号重复或不存在");
        String id=UUID.randomUUID().toString();
        var dir=Files.createDirectory(root.resolve(id));
        write(dir.resolve("dataset.json"),new Dataset(data.version(),chosen));
        var t=new Task(id,input.name().strip(),data.version(),input.rounds(),List.copyOf(input.ids()),
            System.currentTimeMillis(),"running",0,chosen.size()*3*input.rounds(),"准备调用模型",0,Map.of(),List.of());
        put(t);
        active=id; stop=false;
        Thread.startVirtualThread(()->execute(t,chosen));
        return t;
    }
    synchronized Task cancel(String id) {
        require(id.equals(active),"任务已结束");
        stop=true;
        return get(id);
    }
    private void execute(Task t,List<Case> chosen) {
        var dir=root.resolve(t.id());
        var rows=new ArrayList<Row>();
        try {
            for (int n=1;n<=t.rounds();n++) for (Case sample : chosen) {
                var modes=new ArrayList<>(List.of("basic","off","chat"));
                Collections.rotate(modes,(rows.size()/3)%3);
                for (String mode : modes) {
                    if (stop) {
                        put(t.update("cancelled",rows.size(),"已取消，保留完成的明细",Map.of(),List.of()));
                        return;
                    }
                    String step="第 "+n+" 轮 · "+sample.id()+" · "+mode;
                    put(t.update("running",rows.size(),step,Map.of(),List.of()));
                    Row row=runner.run(sample,mode,n);
                    Files.writeString(dir.resolve("details.jsonl"),JSON.writeValueAsString(row)+"\n",
                        StandardOpenOption.CREATE,StandardOpenOption.APPEND);
                    rows.add(row);
                }
            }
            var alerts=new ArrayList<String>();
            var report=Report.build(rows,alerts);
            var groups=rows.stream().collect(Collectors.groupingBy(Row::mode));
            var metrics=new LinkedHashMap<String,Map<String,String>>();
            for (String mode : List.of("basic","off","chat"))
                metrics.put(mode,Report.summary(groups.get(mode)));
            Files.writeString(dir.resolve("report.md"),report);
            put(t.update("done",rows.size(),alerts.isEmpty()?"全部通过":"需要复核",metrics,alerts));
        } catch (Exception e) {
            String msg="执行失败，请检查模型额度、密钥和检索服务";
            if (e instanceof IOException) msg="报告写入失败，请检查数据目录";
            Task failure=t.update("error",rows.size(),get(t.id()).message()+" · "+msg,Map.of(),List.of());
            try { put(failure); }
            catch (IOException ignored) { synchronized (this) { tasks.put(t.id(),failure); } }
            System.err.println("评测异常 "+t.id()+" "+e.getClass().getSimpleName());
        } finally { synchronized (this) { active=null; } }
    }
    Path file(String id,String name) {
        var t=get(id);
        require(List.of("details.jsonl","report.md","dataset.json").contains(name),"无效的报告类型");
        var path=root.resolve(t.id()).resolve(name);
        require(Files.isRegularFile(path),"文件尚未生成");
        return path;
    }
}
