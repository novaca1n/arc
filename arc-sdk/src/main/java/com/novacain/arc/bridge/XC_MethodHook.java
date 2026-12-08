package com.novacain.arc.bridge;

import java.lang.reflect.Member;

/**
 * Full Xposed-compatible method hook callback for `.arc` plugins.
 */
public abstract class XC_MethodHook {
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}

    public interface Unhook {
        Member getHookedMethod();

        XC_MethodHook getCallback();

        void unhook();
    }

    public static final class MethodHookParam {
        public final Member method;
        public final Object thisObject;
        public final Object[] args;

        private Object result;
        private Throwable throwable;
        public boolean returnEarly;

        public MethodHookParam(Member method, Object thisObject, Object[] args) {
            this.method = method;
            this.thisObject = thisObject;
            this.args = args;
        }

        public Object getResult() {
            return result;
        }

        public void setResult(Object result) {
            this.result = result;
            this.throwable = null;
            this.returnEarly = true;
        }

        public Throwable getThrowable() {
            return throwable;
        }

        public boolean hasThrowable() {
            return throwable != null;
        }

        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
            this.result = null;
            this.returnEarly = true;
        }

        public Object getResultOrThrowable() throws Throwable {
            if (throwable != null) {
                throw throwable;
            }
            return result;
        }
    }

    public final void dispatchBefore(MethodHookParam param) throws Throwable {
        beforeHookedMethod(param);
    }

    public final void dispatchAfter(MethodHookParam param) throws Throwable {
        afterHookedMethod(param);
    }
}
