package com.sqloptimizer.rules;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Column;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.*;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.*;

/**
 * 外连接转内连接规则
 * 当 WHERE 子句对右表列有「排斥 NULL」的条件时，LEFT JOIN 可安全改为 INNER JOIN
 * 例如: SELECT * FROM a LEFT JOIN b ON a.id=b.aid WHERE b.status=1
 *    -> SELECT * FROM a INNER JOIN b ON a.id=b.aid WHERE b.status=1
 * 因为 b.status=1 会过滤掉 b 为 NULL 的行，等价于内连接
 */
public class OuterJoinToInnerJoinRule implements RewriteRule {

    @Override
    public String getName() {
        return "OuterJoinToInnerJoin";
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
        List<Join> joins = plainSelect.getJoins();
        if (joins == null || joins.isEmpty()) {
            return statement;
        }

        Expression where = plainSelect.getWhere();
        if (where == null) {
            return statement;
        }

        boolean changed = false;
        FromItem leftFrom = plainSelect.getFromItem();
        for (Join join : joins) {
            if (join.isLeft()) {
                Set<String> rightTableRefs = getTableReferences(join.getRightItem());
                if (!rightTableRefs.isEmpty() && hasNullRejectingPredicateOnTables(where, rightTableRefs)) {
                    join.setLeft(false);
                    changed = true;
                }
            } else if (join.isRight()) {
                Set<String> leftTableRefs = getTableReferences(leftFrom);
                if (!leftTableRefs.isEmpty() && hasNullRejectingPredicateOnTables(where, leftTableRefs)) {
                    join.setRight(false);
                    changed = true;
                }
            }
            leftFrom = join.getRightItem();
        }

        return statement;
    }

    /**
     * 获取 FromItem 对应的表名/别名集合（用于匹配 Column 引用）
     */
    private Set<String> getTableReferences(FromItem fromItem) {
        Set<String> refs = new HashSet<>();
        collectTableRefs(fromItem, refs);
        return refs;
    }

    private void collectTableRefs(FromItem fromItem, Set<String> refs) {
        if (fromItem == null) return;
        if (fromItem instanceof net.sf.jsqlparser.schema.Table table) {
            String name = table.getName();
            if (name != null && !name.isEmpty()) {
                refs.add(name.toUpperCase());
                int dot = name.lastIndexOf('.');
                if (dot > 0) {
                    refs.add(name.substring(dot + 1).toUpperCase());
                }
            }
            if (table.getAlias() != null) {
                refs.add(table.getAlias().getName().toUpperCase());
            }
        } else if (fromItem instanceof net.sf.jsqlparser.statement.select.SubJoin subJoin) {
            collectTableRefs(subJoin.getLeft(), refs);
            if (subJoin.getJoin() != null) {
                collectTableRefs(subJoin.getJoin().getRightItem(), refs);
            }
        }
    }

    /**
     * 检查 WHERE 中是否包含对指定表的排斥 NULL 的谓词
     * 仅考虑 AND 连接的合取，任一合取项满足即可
     */
    private boolean hasNullRejectingPredicateOnTables(Expression where, Set<String> tableRefs) {
        List<Expression> conjuncts = flattenAnd(where);
        for (Expression conj : conjuncts) {
            if (isNullRejectingPredicate(conj, tableRefs)) {
                return true;
            }
        }
        return false;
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

    /**
     * 判断谓词是否排斥 NULL（即右表列为 NULL 时结果为 false）
     * IS NULL 不排斥，其它比较均排斥
     */
    private boolean isNullRejectingPredicate(Expression expr, Set<String> tableRefs) {
        if (expr == null) return false;

        if (expr instanceof IsNullExpression isNull) {
            return false;
        }

        if (expr instanceof net.sf.jsqlparser.expression.NotExpression not) {
            Expression inner = not.getExpression();
            if (inner instanceof IsNullExpression) {
                return referencesTables(expr, tableRefs);
            }
            return referencesTables(expr, tableRefs);
        }

        if (expr instanceof EqualsTo || expr instanceof NotEqualsTo
                || expr instanceof GreaterThan || expr instanceof GreaterThanEquals
                || expr instanceof MinorThan || expr instanceof MinorThanEquals
                || expr instanceof LikeExpression || expr instanceof InExpression
                || expr instanceof Between) {
            return referencesTables(expr, tableRefs);
        }

        return false;
    }

    private boolean referencesTables(Expression expr, Set<String> tableRefs) {
        return collectColumnsAndMatch(expr, tableRefs);
    }

    private boolean collectColumnsAndMatch(Expression expr, Set<String> tableRefs) {
        if (expr == null) return false;
        if (expr instanceof Column col) {
            net.sf.jsqlparser.schema.Table table = col.getTable();
            if (table != null && table.getName() != null) {
                String name = table.getName().toUpperCase();
                if (tableRefs.contains(name)) return true;
                int dot = name.lastIndexOf('.');
                if (dot > 0 && tableRefs.contains(name.substring(dot + 1))) return true;
            }
            return false;
        }
        if (expr instanceof Parenthesis p) {
            return collectColumnsAndMatch(p.getExpression(), tableRefs);
        }
        if (expr instanceof net.sf.jsqlparser.expression.NotExpression not) {
            return collectColumnsAndMatch(not.getExpression(), tableRefs);
        }
        if (expr instanceof net.sf.jsqlparser.expression.operators.relational.ComparisonOperator comp) {
            return collectColumnsAndMatch(comp.getLeftExpression(), tableRefs)
                    || collectColumnsAndMatch(comp.getRightExpression(), tableRefs);
        }
        if (expr instanceof InExpression in) {
            if (collectColumnsAndMatch(in.getLeftExpression(), tableRefs)) return true;
            return in.getRightExpression() != null
                    && collectColumnsAndMatch(in.getRightExpression(), tableRefs);
        }
        if (expr instanceof Between between) {
            if (collectColumnsAndMatch(between.getLeftExpression(), tableRefs)) return true;
            if (collectColumnsAndMatch(between.getBetweenExpressionStart(), tableRefs)) return true;
            return collectColumnsAndMatch(between.getBetweenExpressionEnd(), tableRefs);
        }
        if (expr instanceof IsNullExpression isNull) {
            return collectColumnsAndMatch(isNull.getLeftExpression(), tableRefs);
        }
        if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.AndExpression and) {
            return collectColumnsAndMatch(and.getLeftExpression(), tableRefs)
                    || collectColumnsAndMatch(and.getRightExpression(), tableRefs);
        }
        if (expr instanceof net.sf.jsqlparser.expression.operators.conditional.OrExpression or) {
            return collectColumnsAndMatch(or.getLeftExpression(), tableRefs)
                    || collectColumnsAndMatch(or.getRightExpression(), tableRefs);
        }
        return false;
    }
}
