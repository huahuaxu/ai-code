package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.NotExpression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.GreaterThan;
import net.sf.jsqlparser.expression.operators.relational.GreaterThanEquals;
import net.sf.jsqlparser.expression.operators.relational.MinorThan;
import net.sf.jsqlparser.expression.operators.relational.MinorThanEquals;
import net.sf.jsqlparser.expression.operators.relational.NotEqualsTo;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

/**
 * 简化 NOT 表达式
 * 例如: NOT(a = b)  ->  a <> b
 *      NOT(a > b)   ->  a <= b
 *      NOT(a >= b)  ->  a < b
 */
public class SimplifyNotExpressionRule implements RewriteRule {

    @Override
    public String getName() {
        return "SimplifyNotExpression";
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

        if (expr instanceof NotExpression not) {
            Expression inner = not.getExpression();
            Expression simplified = simplifyNot(inner);
            if (simplified != null) {
                return simplified;
            }
            Expression transformedInner = transform(inner);
            if (transformedInner != inner) {
                return new NotExpression(transformedInner);
            }
        }

        if (expr instanceof AndExpression and) {
            Expression left = transform(and.getLeftExpression());
            Expression right = transform(and.getRightExpression());
            if (left != and.getLeftExpression() || right != and.getRightExpression()) {
                return new AndExpression(left, right);
            }
        } else if (expr instanceof OrExpression or) {
            Expression left = transform(or.getLeftExpression());
            Expression right = transform(or.getRightExpression());
            if (left != or.getLeftExpression() || right != or.getRightExpression()) {
                return new OrExpression(left, right);
            }
        }

        return expr;
    }

    private Expression simplifyNot(Expression inner) {
        if (inner instanceof EqualsTo eq) {
            NotEqualsTo ne = new NotEqualsTo();
            ne.setLeftExpression(eq.getLeftExpression());
            ne.setRightExpression(eq.getRightExpression());
            return ne;
        }
        if (inner instanceof NotEqualsTo ne) {
            EqualsTo eq = new EqualsTo();
            eq.setLeftExpression(ne.getLeftExpression());
            eq.setRightExpression(ne.getRightExpression());
            return eq;
        }
        if (inner instanceof GreaterThan gt) {
            MinorThanEquals le = new MinorThanEquals();
            le.setLeftExpression(gt.getLeftExpression());
            le.setRightExpression(gt.getRightExpression());
            return le;
        }
        if (inner instanceof GreaterThanEquals ge) {
            MinorThan lt = new MinorThan();
            lt.setLeftExpression(ge.getLeftExpression());
            lt.setRightExpression(ge.getRightExpression());
            return lt;
        }
        if (inner instanceof MinorThan lt) {
            GreaterThanEquals ge = new GreaterThanEquals();
            ge.setLeftExpression(lt.getLeftExpression());
            ge.setRightExpression(lt.getRightExpression());
            return ge;
        }
        if (inner instanceof MinorThanEquals le) {
            GreaterThan gt = new GreaterThan();
            gt.setLeftExpression(le.getLeftExpression());
            gt.setRightExpression(le.getRightExpression());
            return gt;
        }
        return null;
    }
}
