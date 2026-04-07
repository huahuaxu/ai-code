package com.sqloptimizer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;

/**
 * SQL 优化改写工具 - 命令行入口
 * 用法:
 *   java -jar sql-optimizer.jar "SELECT * FROM t WHERE 1=1 AND id IN (1)"
 *   java -jar sql-optimizer.jar -f query.sql
 *   echo "SELECT ..." | java -jar sql-optimizer.jar
 */
public class Main {

    public static void main(String[] args) {
        String sql = readSql(args);
        if (sql == null || sql.isBlank()) {
            printUsage();
            System.exit(1);
        }

        SQLOptimizer optimizer = new SQLOptimizer();
        OptimizationResult result = optimizer.optimize(sql);

        System.out.println("=== 原始 SQL ===");
        System.out.println(result.getOriginalSql());
        System.out.println();
        System.out.println("=== 优化结果 ===");
        System.out.println(result);
        if (!result.getErrors().isEmpty()) {
            System.err.println("错误: " + String.join("; ", result.getErrors()));
        }
    }

    private static String readSql(String[] args) {
        if (args.length == 0) {
            return readFromStdin();
        }
        if ("-f".equals(args[0]) && args.length >= 2) {
            return readFromFile(args[1]);
        }
        return String.join(" ", args).trim();
    }

    private static String readFromStdin() {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            return reader.lines().collect(Collectors.joining("\n")).trim();
        } catch (IOException e) {
            System.err.println("读取标准输入失败: " + e.getMessage());
            return null;
        }
    }

    private static String readFromFile(String path) {
        try {
            return Files.readString(Path.of(path), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            System.err.println("读取文件失败: " + e.getMessage());
            return null;
        }
    }

    private static void printUsage() {
        System.out.println("SQL 优化改写工具");
        System.out.println();
        System.out.println("用法:");
        System.out.println("  java -jar sql-optimizer.jar \"SELECT ...\"");
        System.out.println("  java -jar sql-optimizer.jar -f <sql文件>");
        System.out.println("  echo \"SELECT ...\" | java -jar sql-optimizer.jar");
    }
}
