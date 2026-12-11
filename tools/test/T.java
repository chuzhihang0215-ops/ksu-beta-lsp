import com.chuzhihang.ksubeta.core.*;

public class T {
    static int pass=0, fail=0;
    static void ck(String name, boolean cond){
        if(cond){pass++; System.out.println("  ✓ "+name);}
        else {fail++; System.out.println("  ✗ "+name);}
    }
    public static void main(String[] a){
        Target t = Target.byPackage("me.weishu.kernelsu");
        ck("Target 解析 me.weishu.kernelsu", t!=null && t.owner.equals("tiann"));
        ck("Target 解析 Nonexistent 返回 null", Target.byPackage("com.nope")==null);
        ck("主界面判定精确命中", t.isMainActivity("me.weishu.kernelsu.ui.MainActivity"));
        ck("主界面判定后缀兜底", t.isMainActivity("me.weishu.kernelsu.hidden.ui.MainActivity"));
        ck("非主界面不误判", !t.isMainActivity("me.weishu.kernelsu.ui.WebUIActivity"));
        ck("null 安全", !t.isMainActivity(null));

        Build b = new Build(1,100,"dc37f2cfdeadbeef","title",0L,"url",2763L);
        ck("versionCode = base+count", b.versionCode(30000L)==32763L);
        ck("ciLabel", b.ciLabel().equals("#ci_2763"));
        ck("sha8", b.sha8().equals("dc37f2cf"));
        Build noCount = new Build(1,100,"abc","t",0L,"u",-1L);
        ck("无提交数时 versionCode=-1", noCount.versionCode(30000L)==-1L);
        ck("无提交数时 ciLabel 回退 runNumber", noCount.ciLabel().equals("#100"));

        // Installed 是 package-private 逻辑，用反射验证 extractSha
        try {
            java.lang.reflect.Method m = Installed.class.getDeclaredMethod("extractSha", String.class);
            m.setAccessible(true);
            ck("解析 g<sha>", "dc37f2cf".equals(m.invoke(null,"v3.3.1-83-gdc37f2cf")));
            ck("无 sha 返回空", "".equals(m.invoke(null,"v3.3.1")));
            ck("null 返回空", "".equals(m.invoke(null,(String)null)));
        } catch(Exception e){ fail++; System.out.println("  ✗ extractSha 反射失败 "+e); }

        System.out.println("\n结果: "+pass+" 通过, "+fail+" 失败");
        if(fail>0) System.exit(1);
    }
}
