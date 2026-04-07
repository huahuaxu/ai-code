package com.thlsql.sql;

import com.thlsql.model.ThlEvent;
import net.sf.jsqlparser.expression.BinaryExpression;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.NotExpression;
import net.sf.jsqlparser.expression.NullValue;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.arithmetic.Addition;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.Between;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.GreaterThan;
import net.sf.jsqlparser.expression.operators.relational.GreaterThanEquals;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ItemsList;
import net.sf.jsqlparser.expression.operators.relational.IsNullExpression;
import net.sf.jsqlparser.expression.operators.relational.LikeExpression;
import net.sf.jsqlparser.expression.operators.relational.MinorThan;
import net.sf.jsqlparser.expression.operators.relational.MinorThanEquals;
import net.sf.jsqlparser.expression.operators.relational.NotEqualsTo;
import net.sf.jsqlparser.schema.Column;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 对单表行求值 WHERE；支持 AND/OR、比较、IS NULL、简单 LIKE（% 与 _）、IN 列表、BETWEEN。
 */
public final class WhereEvaluator {

    private WhereEvaluator() {
    }

    public static boolean matches(ThlEvent row, Expression where) {
        if (where == null) {
            return true;
        }
        return truth(eval(where, row));
    }

    private static boolean truth(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        return true;
    }

    private static Object eval(Expression expr, ThlEvent row) {
        if (expr == null) {
            return null;
        }
        if (expr instanceof Parenthesis) {
            return eval(((Parenthesis) expr).getExpression(), row);
        }
        if (expr instanceof AndExpression) {
            AndExpression a = (AndExpression) expr;
            return truth(eval(a.getLeftExpression(), row)) && truth(eval(a.getRightExpression(), row));
        }
        if (expr instanceof OrExpression) {
            OrExpression o = (OrExpression) expr;
            return truth(eval(o.getLeftExpression(), row)) || truth(eval(o.getRightExpression(), row));
        }
        if (expr instanceof NotExpression) {
            return !truth(eval(((NotExpression) expr).getExpression(), row));
        }
        if (expr instanceof IsNullExpression) {
            IsNullExpression i = (IsNullExpression) expr;
            Object v = eval(i.getLeftExpression(), row);
            boolean n = v == null;
            return i.isNot() != n;
        }
        if (expr instanceof LikeExpression) {
            return evalLike((LikeExpression) expr, row);
        }
        if (expr instanceof EqualsTo) {
            return compare((BinaryExpression) expr, row, 0);
        }
        if (expr instanceof NotEqualsTo) {
            return compare((BinaryExpression) expr, row, 1);
        }
        if (expr instanceof GreaterThan) {
            return compare((BinaryExpression) expr, row, 2);
        }
        if (expr instanceof GreaterThanEquals) {
            return compare((BinaryExpression) expr, row, 3);
        }
        if (expr instanceof MinorThan) {
            return compare((BinaryExpression) expr, row, 4);
        }
        if (expr instanceof MinorThanEquals) {
            return compare((BinaryExpression) expr, row, 5);
        }
        if (expr instanceof Between) {
            Between b = (Between) expr;
            Object x = eval(b.getLeftExpression(), row);
            Object lo = eval(b.getBetweenExpressionStart(), row);
            Object hi = eval(b.getBetweenExpressionEnd(), row);
            int c1 = compareValues(x, lo);
            int c2 = compareValues(x, hi);
            boolean in = c1 >= 0 && c2 <= 0;
            return b.isNot() != in;
        }
        if (expr instanceof InExpression) {
            InExpression in = (InExpression) expr;
            Object left = eval(in.getLeftExpression(), row);
            ItemsList items = in.getRightItemsList();
            if (items == null) {
                throw new UnsupportedOperationException("Subquery IN is not supported");
            }
            if (!(items instanceof ExpressionList)) {
                throw new UnsupportedOperationException("Unsupported IN list type");
            }
            ExpressionList list = (ExpressionList) items;
            boolean found = false;
            for (Expression e : list.getExpressions()) {
                if (eq(left, eval(e, row))) {
                    found = true;
                    break;
                }
            }
            return in.isNot() != found;
        }
        if (expr instanceof Column) {
            return columnValue(row, (Column) expr);
        }
        if (expr instanceof LongValue) {
            return ((LongValue) expr).getValue();
        }
        if (expr instanceof StringValue) {
            return ((StringValue) expr).getValue();
        }
        if (expr instanceof NullValue) {
            return null;
        }
        if (expr instanceof Addition) {
            Addition a = (Addition) expr;
            Number n1 = asNumber(eval(a.getLeftExpression(), row));
            Number n2 = asNumber(eval(a.getRightExpression(), row));
            if (n1 == null || n2 == null) {
                return null;
            }
            return n1.longValue() + n2.longValue();
        }
        throw new UnsupportedOperationException("Unsupported WHERE expression: " + expr.getClass().getSimpleName());
    }

    private static Object columnValue(ThlEvent row, Column c) {
        String name = c.getColumnName();
        if (c.getTable() != null && c.getTable().getName() != null) {
            String t = c.getTable().getName();
            if (t != null && !t.equalsIgnoreCase(ThlTableSchema.TABLE_NAME)) {
                throw new UnsupportedOperationException("Unknown table qualifier: " + t);
            }
        }
        return row.getColumn(name);
    }

    private static boolean evalLike(LikeExpression like, ThlEvent row) {
        Object l = eval(like.getLeftExpression(), row);
        Object r = eval(like.getRightExpression(), row);
        if (!(r instanceof String)) {
            return false;
        }
        if (l == null) {
            return false;
        }
        String s = l.toString();
        String pattern = likeToRegex((String) r, like.isCaseInsensitive());
        boolean m = Pattern.compile(pattern).matcher(s).matches();
        return like.isNot() != m;
    }

    private static String likeToRegex(String likePattern, boolean caseInsensitive) {
        StringBuilder sb = new StringBuilder();
        if (caseInsensitive) {
            sb.append("(?i)");
        }
        for (int i = 0; i < likePattern.length(); i++) {
            char ch = likePattern.charAt(i);
            if (ch == '%') {
                sb.append(".*");
            } else if (ch == '_') {
                sb.append('.');
            } else if ("\\.[]{}()*+?^$|".indexOf(ch) >= 0) {
                sb.append('\\').append(ch);
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static boolean compare(BinaryExpression be, ThlEvent row, int op) {
        Object l = eval(be.getLeftExpression(), row);
        Object r = eval(be.getRightExpression(), row);
        int c = compareValues(l, r);
        switch (op) {
            case 0:
                return c == 0;
            case 1:
                return c != 0;
            case 2:
                return c > 0;
            case 3:
                return c >= 0;
            case 4:
                return c < 0;
            case 5:
                return c <= 0;
            default:
                throw new IllegalStateException();
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static int compareValues(Object a, Object b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return -1;
        }
        if (b == null) {
            return 1;
        }
        if (a instanceof Boolean && b instanceof Boolean) {
            return Boolean.compare((Boolean) a, (Boolean) b);
        }
        if (a instanceof Number && b instanceof Number) {
            return Double.compare(((Number) a).doubleValue(), ((Number) b).doubleValue());
        }
        if (a instanceof Comparable && a.getClass().isAssignableFrom(b.getClass())) {
            return ((Comparable) a).compareTo(b);
        }
        return a.toString().compareTo(b.toString());
    }

    private static boolean eq(Object a, Object b) {
        if (a == null) {
            return b == null;
        }
        return a.equals(b);
    }

    private static Number asNumber(Object o) {
        if (o instanceof Number) {
            return (Number) o;
        }
        if (o instanceof String) {
            try {
                return new BigDecimal((String) o);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** ORDER BY 表达式求值为可比较的值（用于排序）。 */
    public static Comparable<?> orderValue(ThlEvent row, Expression expr) {
        Object v = eval(expr, row);
        return coerceComparable(v);
    }

    @SuppressWarnings("unchecked")
    private static Comparable<?> coerceComparable(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Comparable) {
            return (Comparable<?>) v;
        }
        return v.toString();
    }

}
