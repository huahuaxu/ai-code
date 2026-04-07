package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.DoubleValue;
import net.sf.jsqlparser.expression.operators.arithmetic.Addition;
import net.sf.jsqlparser.expression.operators.arithmetic.Subtraction;
import net.sf.jsqlparser.expression.operators.arithmetic.Multiplication;
import net.sf.jsqlparser.expression.operators.arithmetic.Division;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

/**
 * 常量折叠规则
 * 例如: WHERE 1 + 1 = 2  ->  WHERE 1 = 1（恒真，可被其他规则移除）
 *      WHERE a + 0       ->  WHERE a（若支持）
 * 简化纯常量算术表达式
 */
public class ConstantFoldingRule implements RewriteRule {

    @Override
    public String getName() {
        return "ConstantFolding";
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
            Expression folded = fold(where);
            if (folded != where) {
                plainSelect.setWhere(folded);
            }
        }
        return statement;
    }

    private Expression fold(Expression expr) {
        if (expr == null) return null;

        if (expr instanceof Addition add) {
            Number left = toNumber(add.getLeftExpression());
            Number right = toNumber(add.getRightExpression());
            if (left != null && right != null) {
                return toExpression(left.doubleValue() + right.doubleValue());
            }
        } else if (expr instanceof Subtraction sub) {
            Number left = toNumber(sub.getLeftExpression());
            Number right = toNumber(sub.getRightExpression());
            if (left != null && right != null) {
                return toExpression(left.doubleValue() - right.doubleValue());
            }
        } else if (expr instanceof Multiplication mul) {
            Number left = toNumber(mul.getLeftExpression());
            Number right = toNumber(mul.getRightExpression());
            if (left != null && right != null) {
                return toExpression(left.doubleValue() * right.doubleValue());
            }
        } else if (expr instanceof Division div) {
            Number left = toNumber(div.getLeftExpression());
            Number right = toNumber(div.getRightExpression());
            if (left != null && right != null && right.doubleValue() != 0) {
                return toExpression(left.doubleValue() / right.doubleValue());
            }
        } else if (expr instanceof AndExpression and) {
            Expression left = fold(and.getLeftExpression());
            Expression right = fold(and.getRightExpression());
            if (left != and.getLeftExpression() || right != and.getRightExpression()) {
                return new AndExpression(left, right);
            }
        } else if (expr instanceof OrExpression or) {
            Expression left = fold(or.getLeftExpression());
            Expression right = fold(or.getRightExpression());
            if (left != or.getLeftExpression() || right != or.getRightExpression()) {
                return new OrExpression(left, right);
            }
        } else if (expr instanceof EqualsTo eq) {
            Expression left = fold(eq.getLeftExpression());
            Expression right = fold(eq.getRightExpression());
            Number leftNum = toNumber(left);
            Number rightNum = toNumber(right);
            if (leftNum != null && rightNum != null) {
                boolean eqResult = leftNum.doubleValue() == rightNum.doubleValue();
                return eqResult ? createTrue() : createFalse();
            }
            if (left != eq.getLeftExpression() || right != eq.getRightExpression()) {
                EqualsTo newEq = new EqualsTo();
                newEq.setLeftExpression(left);
                newEq.setRightExpression(right);
                return newEq;
            }
        }

        return expr;
    }

    private Expression createTrue() {
        EqualsTo eq = new EqualsTo();
        eq.setLeftExpression(new LongValue("1"));
        eq.setRightExpression(new LongValue("1"));
        return eq;
    }

    private Expression createFalse() {
        EqualsTo eq = new EqualsTo();
        eq.setLeftExpression(new LongValue("0"));
        eq.setRightExpression(new LongValue("1"));
        return eq;
    }

    private Number toNumber(Expression expr) {
        if (expr instanceof LongValue lv) {
            try {
                return Long.parseLong(lv.getStringValue());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (expr instanceof DoubleValue dv) {
            try {
                return Double.parseDouble(dv.getValue().toString());
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    private Expression toExpression(double value) {
        if (value == (long) value) {
            return new LongValue(String.valueOf((long) value));
        }
        return new DoubleValue(value);
    }
}
