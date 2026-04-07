package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.Between;
import net.sf.jsqlparser.expression.operators.relational.GreaterThanEquals;
import net.sf.jsqlparser.expression.operators.relational.MinorThanEquals;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

/**
 * 将范围条件合并为 BETWEEN
 * 例如: col >= 1 AND col <= 10  ->  col BETWEEN 1 AND 10
 * 提升可读性，部分数据库对 BETWEEN 有优化
 */
public class UseBetweenRule implements RewriteRule {

    @Override
    public String getName() {
        return "UseBetween";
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
            Expression newWhere = transform(where);
            if (newWhere != where) {
                plainSelect.setWhere(newWhere);
            }
        }
        return statement;
    }

    private Expression transform(Expression expr) {
        if (expr == null) return null;

        if (expr instanceof AndExpression and) {
            Expression left = and.getLeftExpression();
            Expression right = and.getRightExpression();
            Between between = tryConvertToBetween(left, right);
            if (between != null) {
                return between;
            }
            between = tryConvertToBetween(right, left);
            if (between != null) {
                return between;
            }
            Expression newLeft = transform(left);
            Expression newRight = transform(right);
            if (newLeft != left || newRight != right) {
                return new AndExpression(newLeft, newRight);
            }
        }

        return expr;
    }

    private Between tryConvertToBetween(Expression left, Expression right) {
        if (left instanceof GreaterThanEquals ge && right instanceof MinorThanEquals le) {
            if (ge.getLeftExpression().toString().equals(le.getLeftExpression().toString())) {
                Between between = new Between();
                between.setLeftExpression(ge.getLeftExpression());
                between.setBetweenExpressionStart(ge.getRightExpression());
                between.setBetweenExpressionEnd(le.getRightExpression());
                return between;
            }
        }
        return null;
    }
}
