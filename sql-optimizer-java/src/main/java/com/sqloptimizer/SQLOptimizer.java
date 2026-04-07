package com.sqloptimizer;

import com.sqloptimizer.rules.RewriteRule;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * SQL 优化改写引擎
 * 负责 SQL 解析、规则应用和结果输出
 */
public class SQLOptimizer {

    private final List<RewriteRule> rules;
    private final boolean prettyPrint;

    public SQLOptimizer(List<RewriteRule> rules, boolean prettyPrint) {
        this.rules = rules != null ? new ArrayList<>(rules) : new ArrayList<>();
        this.prettyPrint = prettyPrint;
    }

    public SQLOptimizer() {
        this(getDefaultRules(), true);
    }

    /**
     * 获取默认规则列表
     */
    public static List<RewriteRule> getDefaultRules() {
        return Arrays.asList(
                new com.sqloptimizer.rules.RemoveRedundantConditionRule(),
                new com.sqloptimizer.rules.RemoveFalseConditionRule(),
                new com.sqloptimizer.rules.ConstantFoldingRule(),
                new com.sqloptimizer.rules.SimplifyInToEqualsRule(),
                new com.sqloptimizer.rules.OrToInRule(),
                new com.sqloptimizer.rules.SimplifyNotExpressionRule(),
                new com.sqloptimizer.rules.UseBetweenRule(),
                new com.sqloptimizer.rules.RemoveRedundantParenthesesRule(),
                new com.sqloptimizer.rules.ExpandBooleanComparisonRule(),
                new com.sqloptimizer.rules.RemoveRedundantOrderByRule(),
                new com.sqloptimizer.rules.FlattenSimpleSubqueryRule(),
                new com.sqloptimizer.rules.InSubqueryToJoinRule(),
                new com.sqloptimizer.rules.RemoveRedundantEqualityRule(),
                new com.sqloptimizer.rules.PushEqualityToJoinRule(),
                new com.sqloptimizer.rules.OuterJoinToInnerJoinRule(),
                new com.sqloptimizer.rules.RemoveUnusedJoinRule(),
                new com.sqloptimizer.rules.FormatSqlRule()
        );
    }

    /**
     * 对 SQL 应用优化规则
     */
    public OptimizationResult optimize(String sql) {
        List<String> rulesApplied = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        Statement statement;
        try {
            statement = CCJSqlParserUtil.parse(new StringReader(sql));
        } catch (Exception e) {
            return new OptimizationResult(sql, sql, false, rulesApplied,
                    List.of("解析失败: " + e.getMessage()));
        }

        String beforeSql = toSql(statement);
        Statement current = statement;

        for (RewriteRule rule : rules) {
            try {
                Statement next = rule.apply(current);
                String nextSql = toSql(next);
                String currentSql = toSql(current);

                if (!nextSql.equals(currentSql)) {
                    rulesApplied.add(rule.getName());
                    current = next;
                }
            } catch (Exception e) {
                errors.add(rule.getName() + " 应用失败: " + e.getMessage());
            }
        }

        String optimizedSql = toSql(current);
        boolean changed = !optimizedSql.equals(beforeSql);

        return new OptimizationResult(sql, optimizedSql, changed, rulesApplied, errors);
    }

    private String toSql(Statement statement) {
        String sql = statement.toString();
        if (prettyPrint) {
            sql = formatSql(sql);
        }
        return sql.trim();
    }

    private String formatSql(String sql) {
        return sql.replaceAll("\\s+", " ").trim();
    }
}
