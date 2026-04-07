package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.List;

/**
 * 将单值 IN 简化为等值比较
 * 例如: col IN (1)  ->  col = 1
 * 某些优化器对等值比较能更好利用索引
 */
public class SimplifyInToEqualsRule implements RewriteRule {

    @Override
    public String getName() {
        return "SimplifyInToEquals";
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
            Expression newWhere = transformExpression(where);
            if (newWhere != where) {
                plainSelect.setWhere(newWhere);
            }
        }
        return statement;
    }

    private Expression transformExpression(Expression expr) {
        if (expr == null) return null;

        if (expr instanceof InExpression in && !in.isNot()) {
            Expression right = in.getRightExpression();
            if (right instanceof ExpressionList exprList) {
                List<Expression> expressions = exprList.getExpressions();
                if (expressions != null && expressions.size() == 1) {
                    return new EqualsTo(in.getLeftExpression(), expressions.get(0));
                }
            }
        }

        if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.AndExpression and) {
            Expression left = transformExpression(and.getLeftExpression());
            Expression right = transformExpression(and.getRightExpression());
            if (left != and.getLeftExpression() || right != and.getRightExpression()) {
                return new net.sf.jsqlparser.expression.operators.conditional.AndExpression(left, right);
            }
        } else if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.OrExpression or) {
            Expression left = transformExpression(or.getLeftExpression());
            Expression right = transformExpression(or.getRightExpression());
            if (left != or.getLeftExpression() || right != or.getRightExpression()) {
                return new net.sf.jsqlparser.expression.operators.conditional.OrExpression(left, right);
            }
        }

        return expr;
    }
}
