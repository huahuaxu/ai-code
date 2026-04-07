package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.*;

/**
 * 将 WHERE 中的等值谓词下推到 JOIN ON
 * 当 JOIN ON 有 a.x = b.y，且 WHERE 有 a.x = 常量 或 b.y = 常量 时，
 * 将该常量条件加入 ON，便于优化器更早过滤
 * 例如: FROM a JOIN b ON a.id = b.aid WHERE b.aid = 5
 *    -> FROM a JOIN b ON a.id = b.aid AND b.aid = 5
 */
public class PushEqualityToJoinRule implements RewriteRule {

    @Override
    public String getName() {
        return "PushEqualityToJoin";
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
        List<Join> joins = plainSelect.getJoins();
        if (where == null || joins == null || joins.isEmpty()) {
            return statement;
        }

        List<Expression> conjuncts = flattenAnd(where);
        Map<String, EqualsTo> columnEquals = new HashMap<>();
        Set<String> pushedColumns = new HashSet<>();
        List<Expression> remainingWhere = new ArrayList<>();

        for (Expression conj : conjuncts) {
            if (conj instanceof EqualsTo eq) {
                Expression left = eq.getLeftExpression();
                Expression right = eq.getRightExpression();
                if (isColumn(left) && isConstant(right)) {
                    columnEquals.put(normalize(left), eq);
                    remainingWhere.add(conj);
                } else if (isColumn(right) && isConstant(left)) {
                    columnEquals.put(normalize(right), eq);
                    remainingWhere.add(conj);
                } else {
                    remainingWhere.add(conj);
                }
            } else {
                remainingWhere.add(conj);
            }
        }
        if (columnEquals.isEmpty()) {
            return statement;
        }

        boolean changed = false;
        for (Join join : joins) {
            Expression on = join.getOnExpression();
            if (on == null) continue;

            Set<String> joinColumns = new HashSet<>();
            collectJoinColumnPairs(on, joinColumns);

            Expression extraOn = null;
            for (Map.Entry<String, EqualsTo> e : columnEquals.entrySet()) {
                if (joinColumns.contains(e.getKey())) {
                    EqualsTo origEq = e.getValue();
                    EqualsTo newEq = new EqualsTo();
                    newEq.setLeftExpression(origEq.getLeftExpression());
                    newEq.setRightExpression(origEq.getRightExpression());
                    extraOn = extraOn == null ? newEq : new AndExpression(extraOn, newEq);
                    pushedColumns.add(e.getKey());
                    changed = true;
                }
            }
            if (extraOn != null) {
                join.setOnExpression(new AndExpression(on, extraOn));
            }
        }

        if (changed) {
            List<Expression> filteredWhere = new ArrayList<>();
            for (Expression conj : remainingWhere) {
                if (conj instanceof EqualsTo eq) {
                    String colKey = isColumn(eq.getLeftExpression()) ? normalize(eq.getLeftExpression())
                            : (isColumn(eq.getRightExpression()) ? normalize(eq.getRightExpression()) : null);
                    if (colKey == null || !pushedColumns.contains(colKey)) {
                        filteredWhere.add(conj);
                    }
                } else {
                    filteredWhere.add(conj);
                }
            }
            plainSelect.setWhere(buildAnd(filteredWhere));
        }
        return statement;
    }

    private void collectJoinColumnPairs(Expression on, Set<String> out) {
        if (on == null) return;
        if (on instanceof EqualsTo eq) {
            Expression left = eq.getLeftExpression();
            Expression right = eq.getRightExpression();
            if (isColumn(left)) out.add(normalize(left));
            if (isColumn(right)) out.add(normalize(right));
            return;
        }
        if (on instanceof AndExpression and) {
            collectJoinColumnPairs(and.getLeftExpression(), out);
            collectJoinColumnPairs(and.getRightExpression(), out);
        }
    }

    private boolean isColumn(Expression expr) {
        return expr instanceof Column;
    }

    private boolean isConstant(Expression expr) {
        return expr instanceof LongValue || expr instanceof StringValue
                || expr instanceof net.sf.jsqlparser.expression.DoubleValue
                || expr instanceof net.sf.jsqlparser.expression.NullValue
                || (expr != null && isConstantLiteral(expr.toString()));
    }

    private boolean isConstantLiteral(String s) {
        if (s == null) return false;
        s = s.trim();
        if (s.matches("-?\\d+") || s.matches("-?\\d+\\.\\d*")) return true;
        if (s.startsWith("'") && s.endsWith("'") && s.length() >= 2) return true;
        return "NULL".equalsIgnoreCase(s);
    }

    private String normalize(Expression expr) {
        if (expr == null) return null;
        return expr.toString().replaceAll("\\s+", "").toLowerCase();
    }

    private List<Expression> flattenAnd(Expression expr) {
        List<Expression> result = new ArrayList<>();
        flattenAndRec(expr, result);
        return result;
    }

    private void flattenAndRec(Expression expr, List<Expression> out) {
        if (expr == null) return;
        if (expr instanceof AndExpression and) {
            flattenAndRec(and.getLeftExpression(), out);
            flattenAndRec(and.getRightExpression(), out);
        } else {
            out.add(expr);
        }
    }

    private Expression buildAnd(List<Expression> exprs) {
        if (exprs.isEmpty()) return null;
        if (exprs.size() == 1) return exprs.get(0);
        Expression result = exprs.get(0);
        for (int i = 1; i < exprs.size(); i++) {
            result = new AndExpression(result, exprs.get(i));
        }
        return result;
    }
}
