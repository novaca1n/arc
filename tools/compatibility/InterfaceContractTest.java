package com.novacain.arc.compatibility;

import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.tools.ToolProvider;

/**
 * Standalone host test for binary interface evolution.
 */
public final class InterfaceContractTest {
    private static int count;

    public static void main(String[] args) throws Exception {
        scenario("unchanged", "int tick();", "int tick();", "public int tick(){return 1;}", true);
        scenario("new abstract method", "int tick();", "int tick(); void added();", "public int tick(){return 1;}", false);
        scenario("new default method", "int tick();", "int tick(); default void added(){}", "public int tick(){return 1;}", true);
        scenario("changed return descriptor", "int tick();", "long tick();", "public int tick(){return 1;}", false);
        scenario("changed parameter", "void tick(int x);", "void tick(long x);", "public void tick(int x){}", false);
        scenario("overload added", "void tick(int x);", "void tick(int x); void tick(String x);", "public void tick(int x){}", false);
        scenario("removed optional method", "int tick();", "", "public int tick(){return 1;}", true);
        scenario("static method not required", "int tick();", "int tick(); static void helper(){}", "public int tick(){return 1;}", true);
        scenario("covariant bridge", "Object tick();", "Object tick();", "public String tick(){return \"ok\";}", true);
        scenario("static cannot implement", "", "void added();", "public static void added(){}", false);
        System.out.println("InterfaceContract: " + count + " binary compatibility cases passed");
    }

    private static void scenario(String name, String oldApi, String newApi, String body, boolean expected) throws Exception {
        Path dir = Files.createTempDirectory("arc-abi-test-");
        try {
            Path api = dir.resolve("Api.java");
            Path impl = dir.resolve("Impl.java");
            Files.writeString(api, "public interface Api {" + oldApi + "}");
            Files.writeString(impl, "public class Impl implements Api {" + body + "}");
            compile(dir, api, impl);
            Files.writeString(api, "public interface Api {" + newApi + "}");
            compile(dir, api);
            try (URLClassLoader loader = new URLClassLoader(new java.net.URL[]{dir.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
                boolean passed;
                try {
                    InterfaceContract.verify(loader.loadClass("Api"), loader.loadClass("Impl"));
                    passed = true;
                } catch (IllegalStateException e) {
                    if (!e.getMessage().contains("Arc ABI:")) throw e;
                    passed = false;
                }
                if (passed != expected) throw new AssertionError(name + ": " + passed);
                count++;
            }
        } finally {
            try (var paths = Files.walk(dir)) {
                for (Path p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }

    private static void compile(Path dir, Path... sources) {
        var args = new java.util.ArrayList<String>(java.util.List.of("-d", dir.toString()));
        for (Path s : sources) args.add(s.toString());
        if (ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(new String[0])) != 0) {
            throw new AssertionError("Fixture compilation failed");
        }
    }
}
