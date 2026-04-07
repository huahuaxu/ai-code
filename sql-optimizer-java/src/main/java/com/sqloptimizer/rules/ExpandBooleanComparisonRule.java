package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

/**
 * 展开布尔比较
 * 例如: col = 1 (当 1 表示 true)  ->  保持
 *      flag = 0 且 0 表示 false  ->  可转为 NOT flag (需谨慎，此处暂不实现列类型感知)
 * 简化: col = 1 AND col = 1  ->  col = 1 (去重)
 */
public class ExpandBooleanComparisonRule implements RewriteRule {

    @Override
    public String getName() {
        return "ExpandBooleanComparison";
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
            Expression simplified = simplify(where);
            if (simplified != where) {
                plainSelect.setWhere(simplified);
            }
        }
        return statement;
    }

    private Expression simplify(Expression expr) {
        if (expr instanceof AndExpression and) {
            Expression left = simplify(and.getLeftExpression());
            Expression right = simplify(and.getRightExpression());
            if (left.toString().equals(right.toString())) {
                return left;
            }
            return new AndExpression(left, right);
        }
        if (expr instanceof OrExpression or) {
            Expression left = simplify(or.getLeftExpression());
            Expression right = simplify(or.getRightExpression());
            if (left.toString().equals(right.toString())) {
                return left;
            }
            return new OrExpression(left, right);
        }
        return expr;
    }
}
