package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

/**
 * 移除冗余括号
 * 例如: ((a = 1))  ->  a = 1
 */
public class RemoveRedundantParenthesesRule implements RewriteRule {

    @Override
    public String getName() {
        return "RemoveRedundantParentheses";
    }

    @Override
    public Statement apply(Statement statement) {
        if (!(statement instanceof Select)) {
            return statement;
        }
        Select select = (Select) statement;
        if (!(select.getSelectBody() instanceof PlainSelect)) {
            return statement;
        }
        PlainSelect plainSelect = (PlainSelect) select.getSelectBody();
        Expression where = plainSelect.getWhere();
        if (where != null) {
            Expression simplified = unwrapParentheses(where);
            if (simplified != where) {
                plainSelect.setWhere(simplified);
            }
        }
        return statement;
    }

    private Expression unwrapParentheses(Expression expr) {
        while (expr instanceof Parenthesis p) {
            expr = p.getExpression();
        }
        return expr;
    }
}
