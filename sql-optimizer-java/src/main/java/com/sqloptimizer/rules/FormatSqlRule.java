package com.sqloptimizer.rules;

import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;

import java.io.StringReader;

/**
 * SQL 格式化规则
 * 统一空白字符，便于阅读和比较
 */
public class FormatSqlRule implements RewriteRule {

    @Override
    public String getName() {
        return "FormatSql";
    }

    @Override
    public Statement apply(Statement statement) {
        String sql = statement.toString();
        String formatted = sql.replaceAll("\\s+", " ").trim();
        try {
            return CCJSqlParserUtil.parse(new StringReader(formatted));
        } catch (Exception e) {
            return statement;
        }
    }
}
