package com.thlsql.sql;

import com.thlsql.model.ThlEvent;
import com.thlsql.store.ThlEventStore;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Alias;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.AllTableColumns;
import net.sf.jsqlparser.statement.select.Limit;
import net.sf.jsqlparser.statement.select.OrderByElement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectExpressionItem;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 受限 SQL：仅 {@code SELECT ... FROM thl [WHERE ...] [ORDER BY ...] [LIMIT n]}，
 * 可选 {@code SELECT COUNT(*) FROM thl ...}。表名必须为 {@code thl}。
 */
public final class ThlSqlEngine {

    public QueryResult execute(String sql, ThlEventStore store) throws JSQLParserException {
        Statement stmt = CCJSqlParserUtil.parse(sql);
        if (!(stmt instanceof Select)) {
            throw new UnsupportedOperationException("Only SELECT is supported");
        }
        Select sel = (Select) stmt;
        if (!(sel.getSelectBody() instanceof PlainSelect)) {
            throw new UnsupportedOperationException("Only plain SELECT is supported");
        }
        PlainSelect ps = (PlainSelect) sel.getSelectBody();
        validateFrom(ps);
        if (ps.getGroupBy() != null) {
            throw new UnsupportedOperationException("GROUP BY is not supported");
        }
        if (ps.getHaving() != null) {
            throw new UnsupportedOperationException("HAVING is not supported");
        }
        if (ps.getJoins() != null && !ps.getJoins().isEmpty()) {
            throw new UnsupportedOperationException("JOIN is not supported");
        }

        List<ThlEvent> data = store.loadAll();
        List<ThlEvent> filtered = data.stream()
                .filter(e -> WhereEvaluator.matches(e, ps.getWhere()))
                .collect(Collectors.toList());

        if (isCountStar(ps)) {
            return new QueryResult(
                    List.of(projectionAlias(ps, 0, "count")),
                    List.of(new Object[]{(long) filtered.size()}));
        }

        List<String> colNames = resolveOutputColumns(ps);
        sortInPlace(filtered, ps.getOrderByElements());

        long limit = Long.MAX_VALUE;
        long offset = 0;
        if (ps.getLimit() != null) {
            Limit lim = ps.getLimit();
            if (lim.getRowCount() != null) {
                limit = longValue(lim.getRowCount());
            }
            if (lim.getOffset() != null) {
                offset = longValue(lim.getOffset());
            }
        }
        List<ThlEvent> page = slice(filtered, offset, limit);

        List<Object[]> rows = new ArrayList<>();
        for (ThlEvent e : page) {
            rows.add(projectRow(e, ps));
        }
        return new QueryResult(colNames, rows);
    }

    private static void validateFrom(PlainSelect ps) {
        if (!(ps.getFromItem() instanceof Table)) {
            throw new UnsupportedOperationException("FROM must be a single table: thl");
        }
        Table t = (Table) ps.getFromItem();
        String name = t.getName();
        if (name == null || !name.equalsIgnoreCase(ThlTableSchema.TABLE_NAME)) {
            throw new UnsupportedOperationException("Only FROM thl is supported, got: " + name);
        }
    }

    private static boolean isCountStar(PlainSelect ps) {
        List<SelectItem> items = ps.getSelectItems();
        if (items.size() != 1) {
            return false;
        }
        SelectItem si = items.get(0);
        if (!(si instanceof SelectExpressionItem)) {
            return false;
        }
        Expression ex = ((SelectExpressionItem) si).getExpression();
        if (!(ex instanceof Function)) {
            return false;
        }
        Function f = (Function) ex;
        if (!"count".equalsIgnoreCase(f.getName())) {
            return false;
        }
        if (f.isDistinct()) {
            return false;
        }
        if (f.isAllColumns()) {
            return true;
        }
        if (f.getParameters() == null) {
            return true;
        }
        ExpressionList params = f.getParameters();
        List<Expression> exprs = params.getExpressions();
        if (exprs.size() == 1 && exprs.get(0) instanceof AllColumns) {
            return true;
        }
        return false;
    }

    private static String projectionAlias(PlainSelect ps, int index, String fallback) {
        SelectItem si = ps.getSelectItems().get(index);
        if (si instanceof SelectExpressionItem) {
            Alias a = ((SelectExpressionItem) si).getAlias();
            if (a != null) {
                return a.getName();
            }
        }
        return fallback;
    }

    private static List<String> resolveOutputColumns(PlainSelect ps) {
        List<String> out = new ArrayList<>();
        for (SelectItem si : ps.getSelectItems()) {
            if (!(si instanceof SelectExpressionItem)) {
                throw new UnsupportedOperationException("Unsupported select item");
            }
            SelectExpressionItem sei = (SelectExpressionItem) si;
            Expression ex = sei.getExpression();
            Alias alias = sei.getAlias();
            if (ex instanceof AllColumns) {
                if (alias != null) {
                    throw new UnsupportedOperationException("Alias not allowed with *");
                }
                out.addAll(ThlTableSchema.COLUMN_NAMES);
            } else if (ex instanceof AllTableColumns) {
                if (alias != null) {
                    throw new UnsupportedOperationException("Alias not allowed with thl.*");
                }
                out.addAll(ThlTableSchema.COLUMN_NAMES);
            } else if (ex instanceof Column) {
                out.add(alias != null ? alias.getName() : ((Column) ex).getColumnName());
            } else {
                throw new UnsupportedOperationException("Only columns and * are supported in SELECT");
            }
        }
        return out;
    }

    private static Object[] projectRow(ThlEvent e, PlainSelect ps) {
        List<Object> cells = new ArrayList<>();
        for (SelectItem si : ps.getSelectItems()) {
            SelectExpressionItem sei = (SelectExpressionItem) si;
            Expression ex = sei.getExpression();
            if (ex instanceof AllColumns || ex instanceof AllTableColumns) {
                for (String c : ThlTableSchema.COLUMN_NAMES) {
                    cells.add(e.getColumn(c));
                }
            } else if (ex instanceof Column) {
                cells.add(e.getColumn(((Column) ex).getColumnName()));
            } else {
                throw new UnsupportedOperationException("Unsupported projection");
            }
        }
        return cells.toArray();
    }

    private static void sortInPlace(List<ThlEvent> rows, List<OrderByElement> orderBy) {
        if (orderBy == null || orderBy.isEmpty()) {
            return;
        }
        Comparator<ThlEvent> cmp = null;
        for (OrderByElement ob : orderBy) {
            Expression expr = ob.getExpression();
            Comparator<ThlEvent> c = Comparator.comparing(
                    r -> WhereEvaluator.orderValue(r, expr),
                    Comparator.nullsLast(Comparator.naturalOrder()));
            if (!ob.isAsc()) {
                c = c.reversed();
            }
            cmp = cmp == null ? c : cmp.thenComparing(c);
        }
        rows.sort(cmp);
    }

    private static long longValue(Expression e) {
        Expression x = e;
        while (x instanceof net.sf.jsqlparser.expression.Parenthesis) {
            x = ((net.sf.jsqlparser.expression.Parenthesis) x).getExpression();
        }
        if (x instanceof LongValue) {
            return ((LongValue) x).getValue();
        }
        if (x instanceof net.sf.jsqlparser.expression.DoubleValue) {
            return (long) ((net.sf.jsqlparser.expression.DoubleValue) x).getValue();
        }
        throw new UnsupportedOperationException("LIMIT/OFFSET must be numeric literal");
    }

    private static List<ThlEvent> slice(List<ThlEvent> in, long offset, long limit) {
        if (offset < 0 || limit < 0) {
            throw new IllegalArgumentException("OFFSET/LIMIT must be non-negative");
        }
        int from = (int) Math.min(offset, Integer.MAX_VALUE);
        int to = (int) Math.min((long) from + limit, Integer.MAX_VALUE);
        if (from >= in.size()) {
            return List.of();
        }
        return new ArrayList<>(in.subList(from, Math.min(to, in.size())));
    }
}
