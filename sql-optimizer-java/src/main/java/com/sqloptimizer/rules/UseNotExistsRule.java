package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ExistsExpression;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

/**
 * 将 NOT IN (子查询) 改写为 NOT EXISTS (子查询)
 * 注意: 两者在含 NULL 时语义不同，仅在确定无 NULL 时使用
 * 某些数据库对 NOT EXISTS 的优化更好
 */
public class UseNotExistsRule implements RewriteRule {

    @Override
    public String getName() {
        return "UseNotExists";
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
            Expression newWhere = transform(where, plainSelect);
            if (newWhere != where) {
                plainSelect.setWhere(newWhere);
            }
        }
        return statement;
    }

    private Expression transform(Expression expr, PlainSelect parentSelect) {
        if (expr instanceof InExpression in && in.isNot()) {
            Expression rightExpr = in.getRightExpression();
            if (rightExpr instanceof net.sf.jsqlparser.statement.select.SubSelect subSelect) {
                PlainSelect subBody = (PlainSelect) subSelect.getSelectBody();
                if (subBody != null && subBody.getSelectItems() != null && !subBody.getSelectItems().isEmpty()) {
                    ExistsExpression exists = new ExistsExpression();
                    exists.setNot(true);
                    exists.setRightExpression(subSelect);
                    return exists;
                }
            }
        }

        if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.AndExpression and) {
            Expression left = transform(and.getLeftExpression(), parentSelect);
            Expression right = transform(and.getRightExpression(), parentSelect);
            if (left != and.getLeftExpression() || right != and.getRightExpression()) {
                return new net.sf.jsqlparser.expression.operators.conditional.AndExpression(left, right);
            }
        } else if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.OrExpression or) {
            Expression left = transform(or.getLeftExpression(), parentSelect);
            Expression right = transform(or.getRightExpression(), parentSelect);
            if (left != or.getLeftExpression() || right != or.getRightExpression()) {
                return new net.sf.jsqlparser.expression.operators.conditional.OrExpression(left, right);
            }
        }

        return expr;
    }
}
