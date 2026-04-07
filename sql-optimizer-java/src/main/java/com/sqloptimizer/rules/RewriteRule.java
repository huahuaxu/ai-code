package com.sqloptimizer.rules;

import net.sf.jsqlparser.statement.Statement;

/**
 * SQL 改写规则接口
 * 所有优化规则需实现此接口
 */
public interface RewriteRule {

    /**
     * 规则名称，用于日志和结果展示
     */
    String getName();

    /**
     * 对 SQL 语句应用改写规则
     *
     * @param statement 解析后的 SQL 语句
     * @return 改写后的新 Statement，若未发生改变可返回原对象
     */
    Statement apply(Statement statement);
}
