package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.*;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.ArrayList;
import java.util.List;

/**
 * 将非相关 IN 子查询转换为 JOIN
 * 当 col IN (SELECT col2 FROM t2 [WHERE ...]) 无对外引用时，可改写为 INNER JOIN
 * 例如: SELECT * FROM t1 WHERE t1.id IN (SELECT aid FROM t2)
 *    -> SELECT t1.* FROM t1 INNER JOIN (SELECT DISTINCT aid FROM t2) sub ON t1.id = sub.aid
 */
public class InSubqueryToJoinRule implements RewriteRule {

    @Override
    public String getName() {
        return "InSubqueryToJoin";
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
        if (where == null) return statement;

        Expression newWhere = transform(where, plainSelect);
        if (newWhere != where) {
            plainSelect.setWhere(newWhere);
        }
        return statement;
    }

    private Expression transform(Expression expr, PlainSelect ps) {
        if (expr == null) return null;

        if (expr instanceof InExpression in && !in.isNot()) {
            Expression right = in.getRightExpression();
            if (right instanceof net.sf.jsqlparser.statement.select.SubSelect subSelect) {
                PlainSelect subBody = tryGetPlainSelect(subSelect.getSelectBody());
                if (subBody != null && isSimpleNonCorrelatedSubquery(subBody)
                        && subBody.getSelectItems() != null && subBody.getSelectItems().size() == 1) {

                    SelectItem item = subBody.getSelectItems().get(0);
                    if (item instanceof SelectExpressionItem sei
                            && sei.getExpression() instanceof Column subCol) {

                        Expression leftCol = in.getLeftExpression();
                        if (leftCol instanceof Column) {
                            PlainSelect derived = createDerivedSelect(subBody, subCol);
                            SubSelect subFrom = new SubSelect();
                            subFrom.setSelectBody(derived);
                            subFrom.setAlias(new net.sf.jsqlparser.expression.Alias("_sub", false));

                            Join join = new Join();
                            join.setInner(true);
                            join.setRightItem(subFrom);
                            Column subColRef = new Column(new net.sf.jsqlparser.schema.Table("_sub"), subCol.getColumnName());
                            join.setOnExpression(new EqualsTo(leftCol, subColRef));

                            if (ps.getJoins() == null) {
                                ps.setJoins(new ArrayList<>());
                            }
                            ps.getJoins().add(0, join);
                            return removeInFromWhere(ps.getWhere(), in);
                        }
                    }
                }
            }
        }

        if (expr instanceof AndExpression and) {
            Expression left = transform(and.getLeftExpression(), ps);
            Expression right = transform(and.getRightExpression(), ps);
            if (left != and.getLeftExpression() || right != and.getRightExpression()) {
                return new AndExpression(left, right);
            }
        } else if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.OrExpression or) {
            Expression left = transform(or.getLeftExpression(), ps);
            Expression right = transform(or.getRightExpression(), ps);
            if (left != or.getLeftExpression() || right != or.getRightExpression()) {
                return new net.sf.jsqlparser.expression.operators.conditional.OrExpression(left, right);
            }
        }

        return expr;
    }

    private Expression removeInFromWhere(Expression where, InExpression toRemove) {
        if (where == null) return null;
        if (where == toRemove) return null;

        if (where instanceof AndExpression and) {
            Expression left = removeInFromWhere(and.getLeftExpression(), toRemove);
            Expression right = removeInFromWhere(and.getRightExpression(), toRemove);
            if (left == null) return right;
            if (right == null) return left;
            return new AndExpression(left, right);
        }
        return where;
    }

    private PlainSelect createDerivedSelect(PlainSelect subBody, Column selectCol) {
        PlainSelect derived = new PlainSelect();
        derived.setSelectItems(List.of(new SelectExpressionItem(new Column(selectCol.getColumnName()))));
        derived.setFromItem(subBody.getFromItem());
        derived.setWhere(subBody.getWhere());
        derived.setJoins(subBody.getJoins());
        derived.setDistinct(true);
        return derived;
    }

    private PlainSelect tryGetPlainSelect(SelectBody body) {
        if (body instanceof PlainSelect ps) return ps;
        if (body instanceof Select s && s.getSelectBody() instanceof PlainSelect ps) return ps;
        return null;
    }

    private boolean isSimpleNonCorrelatedSubquery(PlainSelect sub) {
        if (sub.getGroupBy() != null && !sub.getGroupBy().getGroupByExpressions().isEmpty()) return false;
        if (sub.getHaving() != null) return false;
        if (sub.isDistinct()) return false;
        if (sub.getJoins() != null && !sub.getJoins().isEmpty()) return false;
        return true;
    }
}
