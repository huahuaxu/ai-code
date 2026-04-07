package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.ArrayList;
import java.util.List;

/**
 * 将同列多等值 OR 合并为 IN
 * 例如: col = 1 OR col = 2 OR col = 3  ->  col IN (1, 2, 3)
 * 便于优化器利用索引做范围/多点查找
 */
public class OrToInRule implements RewriteRule {

    @Override
    public String getName() {
        return "OrToIn";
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

        if (expr instanceof OrExpression or) {
            List<EqualsTo> sameColumnEquals = new ArrayList<>();
            List<Expression> otherParts = new ArrayList<>();
            collectOrParts(or, sameColumnEquals, otherParts);

            if (sameColumnEquals.size() >= 2) {
                Expression col = sameColumnEquals.get(0).getLeftExpression();
                List<Expression> values = new ArrayList<>();
                for (EqualsTo eq : sameColumnEquals) {
                    values.add(eq.getRightExpression());
                }
                InExpression inExpr = new InExpression();
                inExpr.setLeftExpression(col);
                inExpr.setRightExpression(new ExpressionList(values));
                inExpr.setNot(false);

                if (otherParts.isEmpty()) {
                    return inExpr;
                }
                Expression combined = inExpr;
                for (Expression other : otherParts) {
                    combined = new OrExpression(combined, transform(other));
                }
                return combined;
            }
        }

        if (expr instanceof OrExpression or) {
            Expression left = transform(or.getLeftExpression());
            Expression right = transform(or.getRightExpression());
            if (left != or.getLeftExpression() || right != or.getRightExpression()) {
                return new OrExpression(left, right);
            }
        } else if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.AndExpression and) {
            Expression left = transform(and.getLeftExpression());
            Expression right = transform(and.getRightExpression());
            if (left != and.getLeftExpression() || right != and.getRightExpression()) {
                return new net.sf.jsqlparser.expression.operators.conditional.AndExpression(left, right);
            }
        }

        return expr;
    }

    private void collectOrParts(OrExpression or, List<EqualsTo> sameColumnEquals, List<Expression> otherParts) {
        List<Expression> stack = new ArrayList<>();
        stack.add(or.getLeftExpression());
        stack.add(or.getRightExpression());

        while (!stack.isEmpty()) {
            Expression e = stack.remove(stack.size() - 1);
            if (e instanceof OrExpression subOr) {
                stack.add(subOr.getLeftExpression());
                stack.add(subOr.getRightExpression());
            } else if (e instanceof EqualsTo eq) {
                Expression left = eq.getLeftExpression();
                if (isSimpleColumn(left) && isLiteralOrSimpleValue(eq.getRightExpression())) {
                    sameColumnEquals.add(eq);
                } else {
                    otherParts.add(e);
                }
            } else {
                otherParts.add(e);
            }
        }

        if (sameColumnEquals.size() >= 2) {
            String firstCol = sameColumnEquals.get(0).getLeftExpression().toString();
            List<EqualsTo> sameCol = new ArrayList<>();
            List<Expression> rest = new ArrayList<>();
            for (EqualsTo eq : sameColumnEquals) {
                if (eq.getLeftExpression().toString().equals(firstCol)) {
                    sameCol.add(eq);
                } else {
                    rest.add(eq);
                }
            }
            sameColumnEquals.clear();
            sameColumnEquals.addAll(sameCol);
            otherParts.addAll(rest);
        }
    }

    private boolean isSimpleColumn(Expression expr) {
        return expr instanceof Column || (expr.toString().matches("[a-zA-Z_][a-zA-Z0-9_.]*"));
    }

    private boolean isLiteralOrSimpleValue(Expression expr) {
        if (expr instanceof net.sf.jsqlparser.expression.LongValue
                || expr instanceof net.sf.jsqlparser.expression.StringValue
                || expr instanceof net.sf.jsqlparser.expression.DoubleValue
                || expr instanceof net.sf.jsqlparser.expression.HexValue
                || expr instanceof net.sf.jsqlparser.expression.NullValue) {
            return true;
        }
        String s = expr.toString();
        return s.matches("-?\\d+") || s.matches("'[^']*'") || s.equals("NULL");
    }
}
