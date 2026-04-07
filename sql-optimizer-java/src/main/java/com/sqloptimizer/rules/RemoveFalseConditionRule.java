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
 * 处理永假条件
 * 例如: WHERE 1=0 或 WHERE 0=1  ->  可添加 LIMIT 0 提示空结果（或移除 WHERE 并加 LIMIT 0）
 *      WHERE ... AND 1=0         ->  简化为 WHERE 1=0（短路）
 */
public class RemoveFalseConditionRule implements RewriteRule {

    @Override
    public String getName() {
        return "RemoveFalseCondition";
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
        if (simplified != null && isFalseConstant(simplified)) {
            plainSelect.setWhere(simplified);
            if (plainSelect.getLimit() == null) {
                plainSelect.setLimit(new net.sf.jsqlparser.expression.LongValue(0));
            }
        } else if (simplified != where && simplified != null) {
            plainSelect.setWhere(simplified);
        }

        return statement;
    }

    private Expression simplify(Expression expr) {
        if (expr == null) return null;
        if (isFalseConstant(expr)) return expr;

        if (expr instanceof AndExpression and) {
            Expression left = simplify(and.getLeftExpression());
            Expression right = simplify(and.getRightExpression());
            if (isFalseConstant(left) || isFalseConstant(right)) {
                return createFalse();
            }
            if (left == null) return right;
            if (right == null) return left;
            return new AndExpression(left, right);
        } else if (expr instanceof OrExpression or) {
            Expression left = simplify(or.getLeftExpression());
            Expression right = simplify(or.getRightExpression());
            if (isFalseConstant(left)) return right;
            if (isFalseConstant(right)) return left;
            if (left == null || right == null) return null;
            return new OrExpression(left, right);
        }

        return expr;
    }

    private boolean isFalseConstant(Expression expr) {
        if (expr instanceof EqualsTo eq) {
            Expression left = eq.getLeftExpression();
            Expression right = eq.getRightExpression();
            return (isZero(left) && isOne(right)) || (isOne(left) && isZero(right));
        }
        return false;
    }

    private boolean isZero(Expression expr) {
        if (expr instanceof LongValue lv) {
            return "0".equals(lv.getStringValue());
        }
        return false;
    }

    private boolean isOne(Expression expr) {
        if (expr instanceof LongValue lv) {
            return "1".equals(lv.getStringValue());
        }
        return false;
    }

    private Expression createFalse() {
        EqualsTo eq = new EqualsTo();
        eq.setLeftExpression(new LongValue("0"));
        eq.setRightExpression(new LongValue("1"));
        return eq;
    }
}
