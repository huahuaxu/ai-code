package com.sqloptimizer.rules;

import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.*;
import net.sf.jsqlparser.statement.select.PlainSelect;

import java.util.List;

/**
 * 展平简单的 FROM 子查询
 * 当子查询仅为单表 SELECT * 且无 WHERE/GROUP BY/HAVING 时，直接使用表引用
 * 例如: FROM (SELECT * FROM t) x  ->  FROM t x
 */
public class FlattenSimpleSubqueryRule implements RewriteRule {

    @Override
    public String getName() {
        return "FlattenSimpleSubquery";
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

        boolean changed = false;

        FromItem from = plainSelect.getFromItem();
        FromItem newFrom = flattenFromItem(from);
        if (newFrom != from) {
            plainSelect.setFromItem(newFrom);
            changed = true;
        }

        if (plainSelect.getJoins() != null) {
            for (Join join : plainSelect.getJoins()) {
                FromItem right = join.getRightItem();
                FromItem newRight = flattenFromItem(right);
                if (newRight != right) {
                    join.setRightItem(newRight);
                    changed = true;
                }
            }
        }

        return statement;
    }

    private FromItem flattenFromItem(FromItem item) {
        if (item == null) return item;

        SelectBody body = null;
        net.sf.jsqlparser.expression.Alias alias = null;

        if (item instanceof SubSelect sub) {
            body = sub.getSelectBody();
            alias = sub.getAlias();
        } else {
            return item;
        }

        if (!(body instanceof PlainSelect subPs)) {
            return item;
        }

        if (!isSimpleSelect(subPs)) {
            return item;
        }

        FromItem innerFrom = subPs.getFromItem();
        if (!(innerFrom instanceof Table innerTable)) {
            return item;
        }

        Table result = new Table(innerTable.getSchemaName(), innerTable.getName());
        if (alias != null) {
            result.setAlias(alias);
        }
        return result;
    }

    private boolean isSimpleSelect(PlainSelect ps) {
        if (ps.getWhere() != null) return false;
        if (ps.getGroupBy() != null && !ps.getGroupBy().getGroupByExpressions().isEmpty()) return false;
        if (ps.getHaving() != null) return false;
        if (ps.getJoins() != null && !ps.getJoins().isEmpty()) return false;
        if (ps.isDistinct()) return false;
        if (ps.getLimit() != null) return false;
        if (ps.getOrderByElements() != null && !ps.getOrderByElements().isEmpty()) return false;

        List<SelectItem> items = ps.getSelectItems();
        if (items == null || items.size() != 1) return false;
        return items.get(0) instanceof AllColumns || items.get(0) instanceof AllTableColumns;
    }
}
