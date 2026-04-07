package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Column;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.*;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.*;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.*;

/**
 * 移除未使用的连接（去连接）
 * 1. LEFT JOIN: 当右表列未被 SELECT/WHERE/ORDER BY/GROUP BY 引用时，可移除
 * 2. 冗余自连接: A JOIN A a2 ON a.id=a2.id 且仅使用 a 的列时，可简化为 A
 */
public class RemoveUnusedJoinRule implements RewriteRule {

    @Override
    public String getName() {
        return "RemoveUnusedJoin";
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
        PlainSelect ps = (PlainSelect) select.getSelectBody();
        List<Join> joins = ps.getJoins();
        if (joins == null || joins.isEmpty()) {
            return statement;
        }
        if (hasSelectAll(ps)) {
            return statement;
        }

        List<Join> newJoins = new ArrayList<>();
        boolean changed = false;
        FromItem leftFrom = ps.getFromItem();

        for (int i = 0; i < joins.size(); i++) {
            Join join = joins.get(i);
            Set<String> usedRefsExcludingThisJoin = collectUsedRefsExcludingJoin(ps, joins, i);
            Set<String> joinRightRefs = getTableRefs(join.getRightItem());
            Set<String> joinLeftRefs = getTableRefs(leftFrom);

            boolean removeJoin = false;

            if (join.isLeft() && !join.isRight()) {
                if (joinRightRefs.stream().noneMatch(usedRefsExcludingThisJoin::contains)) {
                    removeJoin = true;
                }
            } else if (join.isRight() && !join.isLeft()) {
                if (joinLeftRefs.stream().noneMatch(usedRefsExcludingThisJoin::contains)) {
                    removeJoin = true;
                }
            } else if (join.isInner()) {
                if (isRedundantSelfJoin(join, leftFrom, joinRightRefs, joinLeftRefs)
                        && joinRightRefs.stream().noneMatch(usedRefsExcludingThisJoin::contains)) {
                    removeJoin = true;
                }
            }

            if (removeJoin) {
                changed = true;
            } else {
                newJoins.add(join);
                leftFrom = join.getRightItem();
            }
        }

        if (changed) {
            ps.setJoins(newJoins.isEmpty() ? null : newJoins);
        }

        return statement;
    }

    private boolean isRedundantSelfJoin(Join join, FromItem leftFrom,
                                        Set<String> rightRefs, Set<String> leftRefs) {
        String leftBaseName = getSingleTableName(leftFrom);
        String rightBaseName = getSingleTableName(join.getRightItem());
        if (leftBaseName == null || rightBaseName == null) return false;
        return leftBaseName.equalsIgnoreCase(rightBaseName);
    }

    private String getSingleTableName(FromItem item) {
        if (item instanceof Table t) {
            return t.getName();
        }
        return null;
    }

    private boolean hasSelectAll(PlainSelect ps) {
        if (ps.getSelectItems() == null) return false;
        return ps.getSelectItems().stream().anyMatch(AllColumns.class::isInstance);
    }

    private Set<String> collectUsedRefsExcludingJoin(PlainSelect ps, List<Join> allJoins, int excludeIndex) {
        Set<String> refs = new HashSet<>();
        if (ps.getSelectItems() != null) {
            for (SelectItem item : ps.getSelectItems()) {
                if (item instanceof SelectExpressionItem sei) {
                    collectColumnRefs(sei.getExpression(), refs);
                } else if (item instanceof AllTableColumns atc && atc.getTable() != null) {
                    refs.add(atc.getTable().getName().toUpperCase());
                    if (atc.getTable().getAlias() != null) {
                        refs.add(atc.getTable().getAlias().getName().toUpperCase());
                    }
                }
            }
        }
        if (ps.getWhere() != null) {
            collectColumnRefs(ps.getWhere(), refs);
        }
        if (ps.getOrderByElements() != null) {
            for (OrderByElement e : ps.getOrderByElements()) {
                collectColumnRefs(e.getExpression(), refs);
            }
        }
        if (ps.getGroupBy() != null && ps.getGroupBy().getGroupByExpressions() != null) {
            for (Expression e : ps.getGroupBy().getGroupByExpressions()) {
                collectColumnRefs(e, refs);
            }
        }
        for (int i = 0; i < allJoins.size(); i++) {
            if (i != excludeIndex) {
                Join j = allJoins.get(i);
                if (j.getOnExpression() != null) {
                    collectColumnRefs(j.getOnExpression(), refs);
                }
            }
        }
        return refs;
    }

    private void collectColumnRefs(Expression expr, Set<String> refs) {
        if (expr == null) return;
        if (expr instanceof Column col) {
            Table t = col.getTable();
            if (t != null && t.getName() != null) {
                refs.add(t.getName().toUpperCase());
                if (t.getAlias() != null) {
                    refs.add(t.getAlias().getName().toUpperCase());
                }
            }
        }
        if (expr instanceof Parenthesis p) {
            collectColumnRefs(p.getExpression(), refs);
        }
        if (expr instanceof net.sf.jsqlparser.expression.NotExpression not) {
            collectColumnRefs(not.getExpression(), refs);
        }
        if (expr instanceof ComparisonOperator comp) {
            collectColumnRefs(comp.getLeftExpression(), refs);
            collectColumnRefs(comp.getRightExpression(), refs);
        }
        if (expr instanceof InExpression in) {
            collectColumnRefs(in.getLeftExpression(), refs);
            if (in.getRightExpression() != null) {
                collectColumnRefs(in.getRightExpression(), refs);
            }
        }
        if (expr instanceof Between b) {
            collectColumnRefs(b.getLeftExpression(), refs);
            collectColumnRefs(b.getBetweenExpressionStart(), refs);
            collectColumnRefs(b.getBetweenExpressionEnd(), refs);
        }
        if (expr instanceof AndExpression and) {
            collectColumnRefs(and.getLeftExpression(), refs);
            collectColumnRefs(and.getRightExpression(), refs);
        }
        if (expr instanceof OrExpression or) {
            collectColumnRefs(or.getLeftExpression(), refs);
            collectColumnRefs(or.getRightExpression(), refs);
        }
    }

    private Set<String> getTableRefs(FromItem item) {
        Set<String> refs = new HashSet<>();
        collectTableRefs(item, refs);
        return refs;
    }

    private void collectTableRefs(FromItem item, Set<String> refs) {
        if (item == null) return;
        if (item instanceof Table table) {
            if (table.getName() != null) {
                refs.add(table.getName().toUpperCase());
                int dot = table.getName().lastIndexOf('.');
                if (dot > 0) {
                    refs.add(table.getName().substring(dot + 1).toUpperCase());
                }
            }
            if (table.getAlias() != null) {
                refs.add(table.getAlias().getName().toUpperCase());
            }
        } else if (item instanceof SubSelect sub) {
            if (sub.getAlias() != null) {
                refs.add(sub.getAlias().getName().toUpperCase());
            }
        } else if (item instanceof net.sf.jsqlparser.statement.select.SubJoin subJoin) {
            collectTableRefs(subJoin.getLeft(), refs);
            if (subJoin.getJoin() != null) {
                collectTableRefs(subJoin.getJoin().getRightItem(), refs);
            }
        }
    }
}
