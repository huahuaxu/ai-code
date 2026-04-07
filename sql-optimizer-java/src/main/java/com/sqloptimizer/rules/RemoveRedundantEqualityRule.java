package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.*;

/**
 * 基于等值传递移除冗余等值谓词
 * 若 A=B, B=C 可推出 A=C，则 A=C 为冗余可移除
 * 例如: a.id = b.aid AND b.aid = 5 AND a.id = 5
 *    ->  a.id = b.aid AND b.aid = 5
 */
public class RemoveRedundantEqualityRule implements RewriteRule {

    @Override
    public String getName() {
        return "RemoveRedundantEquality";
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

        List<EqualsTo> allEqualities = new ArrayList<>();
        collectEqualities(plainSelect.getWhere(), allEqualities);
        if (plainSelect.getJoins() != null) {
            for (Join join : plainSelect.getJoins()) {
                if (join.getOnExpression() != null) {
                    collectEqualities(join.getOnExpression(), allEqualities);
                }
            }
        }
        if (allEqualities.isEmpty()) {
            return statement;
        }

        Set<EqualsTo> nonRedundant = computeMinimalEqualitySet(allEqualities);
        if (nonRedundant.size() >= allEqualities.size()) {
            return statement;
        }

        Expression newWhere = rebuildWhereWithoutRedundant(plainSelect.getWhere(), nonRedundant);
        if (newWhere != plainSelect.getWhere()) {
            plainSelect.setWhere(newWhere);
        }

        return statement;
    }

    private void collectEqualities(Expression expr, List<EqualsTo> out) {
        if (expr == null) return;
        if (expr instanceof EqualsTo eq) {
            out.add(eq);
            return;
        }
        if (expr instanceof AndExpression and) {
            collectEqualities(and.getLeftExpression(), out);
            collectEqualities(and.getRightExpression(), out);
        }
    }

    private Set<EqualsTo> computeMinimalEqualitySet(List<EqualsTo> equalities) {
        UnionFind<String> uf = new UnionFind<>();
        Set<EqualsTo> minimal = new LinkedHashSet<>();

        for (EqualsTo eq : equalities) {
            String left = normalizeExpr(eq.getLeftExpression());
            String right = normalizeExpr(eq.getRightExpression());
            if (left == null || right == null) {
                minimal.add(eq);
                continue;
            }
            if (uf.connected(left, right)) {
                continue;
            }
            uf.union(left, right);
            minimal.add(eq);
        }
        return minimal;
    }

    private String normalizeExpr(Expression expr) {
        if (expr == null) return null;
        return expr.toString().replaceAll("\\s+", "").toLowerCase();
    }

    private Expression rebuildWhereWithoutRedundant(Expression where, Set<EqualsTo> keepEqualities) {
        List<Expression> conjuncts = flattenAnd(where);
        List<Expression> kept = new ArrayList<>();
        Set<String> keepKeys = new HashSet<>();
        for (EqualsTo eq : keepEqualities) {
            keepKeys.add(equalityKey(eq));
        }

        for (Expression conj : conjuncts) {
            if (conj instanceof EqualsTo eq) {
                if (keepKeys.contains(equalityKey(eq))) {
                    kept.add(conj);
                }
            } else {
                kept.add(conj);
            }
        }

        return buildAnd(kept);
    }

    private String equalityKey(EqualsTo eq) {
        String l = normalizeExpr(eq.getLeftExpression());
        String r = normalizeExpr(eq.getRightExpression());
        if (l == null || r == null) return eq.toString();
        return l.compareTo(r) < 0 ? l + "=" + r : r + "=" + l;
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

    private static class UnionFind<T> {
        private final Map<T, T> parent = new HashMap<>();

        T find(T x) {
            parent.putIfAbsent(x, x);
            if (!parent.get(x).equals(x)) {
                parent.put(x, find(parent.get(x)));
            }
            return parent.get(x);
        }

        void union(T x, T y) {
            T px = find(x);
            T py = find(y);
            if (!px.equals(py)) {
                parent.put(px, py);
            }
        }

        boolean connected(T x, T y) {
            return find(x).equals(find(y));
        }
    }
}
