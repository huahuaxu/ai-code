package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

/**
 * 移除冗余条件规则
 * 例如: WHERE 1=1 AND a=b  ->  WHERE a=b
 *      WHERE (1=1)         ->  移除整个 WHERE
 */
public class RemoveRedundantConditionRule implements RewriteRule {

    @Override
    public String getName() {
        return "RemoveRedundantCondition";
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
        if (where == null) {
            return statement;
        }

        Expression simplified = simplify(where);
        if (simplified == null || isTrueConstant(simplified)) {
            plainSelect.setWhere(null);
        } else if (simplified != where) {
            plainSelect.setWhere(simplified);
        }

        return statement;
    }

    private Expression simplify(Expression expr) {
        if (expr == null) return null;
        if (isTrueConstant(expr)) return null;

        if (expr instanceof AndExpression and) {
            Expression left = simplify(and.getLeftExpression());
            Expression right = simplify(and.getRightExpression());
            if (left == null) return right;
            if (right == null) return left;
            if (left != and.getLeftExpression() || right != and.getRightExpression()) {
                return new AndExpression(left, right);
            }
        } else if (expr instanceof OrExpression or) {
            Expression left = simplify(or.getLeftExpression());
            Expression right = simplify(or.getRightExpression());
            if (left == null || right == null || isTrueConstant(left) || isTrueConstant(right)) {
                return null; // true OR x -> true
            }
            if (left != or.getLeftExpression() || right != or.getRightExpression()) {
                return new OrExpression(left, right);
            }
        }

        return expr;
    }

    private boolean isTrueConstant(Expression expr) {
        if (expr instanceof EqualsTo eq) {
            Expression left = eq.getLeftExpression();
            Expression right = eq.getRightExpression();
            return isOne(left) && isOne(right);
        }
        return false;
    }

    private boolean isOne(Expression expr) {
        if (expr instanceof LongValue lv) {
            return "1".equals(lv.getStringValue());
        }
        return false;
    }
}
