package com.calcite.tool.sql;

import org.apache.calcite.sql.SqlBasicCall;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlJoin;
import org.apache.calcite.sql.SqlLiteral;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlNodeList;
import org.apache.calcite.sql.SqlOrderBy;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlWith;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.util.SqlBasicVisitor;
import org.apache.calcite.sql.util.SqlShuttle;
import org.apache.calcite.sql.validate.SqlValidator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 从 Calcite {@link SqlNode}（通常为 {@link SqlSelect} 或外包 {@link SqlOrderBy}/{@link SqlWith}）
 * 中抽取<strong>至少包含一个 {@link SqlLiteral}</strong> 的谓词子树。
 *
 * <ul>
 *   <li>对 <code>AND</code> / <code>OR</code> 递归下钻，分别收集各分支下的谓词（合取、析取均展开到叶子谓词）。</li>
 *   <li>对 <code>NOT</code> 作为整体：若整棵 <code>NOT(...)</code> 含字面量则保留该节点，不再下钻（避免语义丢失）。</li>
 *   <li>收集范围：<code>WHERE</code>、<code>HAVING</code>、所有 <code>JOIN ... ON</code> 条件；<code>FROM</code> 中派生表内的子查询递归处理。</li>
 *   <li>{@link #extract(SqlNode, SqlValidator)}：先 {@link SqlValidator#validate(SqlNode)}，列名会变为解析后的限定名（通常为 <code>表别名.列名</code>）。</li>
 * </ul>
 */
public final class PredicateWithLiteralExtractor {

    private PredicateWithLiteralExtractor() {
    }

    /**
     * 从整条查询（或外包 OrderBy/With）抽取谓词，按遍历顺序去重（同一对象只出现一次）。
     * 列标识符保持解析前形态（如仅有 <code>e.sal</code> 或裸列名）。
     */
    public static List<SqlNode> extract(SqlNode root) {
        SqlSelect select = unwrapToSelect(root);
        if (select == null) {
            return List.of();
        }
        Set<SqlNode> seen = new LinkedHashSet<>();
        List<SqlNode> out = new ArrayList<>();
        extractFromSelect(select, out, seen);
        return Collections.unmodifiableList(out);
    }

    /**
     * 先校验再抽取：{@link SqlIdentifier} 会带校验器解析出的限定名（一般为 <code>表别名.列名</code>，与 Calcite 配置有关）。
     *
     * @param root      解析得到的顶层 {@link SqlNode}（可与 {@link #extract(SqlNode)} 相同）
     * @param validator 基于真实/最小 {@link org.apache.calcite.schema.SchemaPlus} 构造的校验器
     */
    public static List<SqlNode> extract(SqlNode root, SqlValidator validator) {
        SqlNode validated = validator.validate(root);
        return extract(validated);
    }

    private static void extractFromSelect(SqlSelect select, List<SqlNode> out, Set<SqlNode> seen) {
        extractFromFromClause(select.getFrom(), out, seen);
        collectFromExpression(select.getWhere(), out, seen);
        collectFromExpression(select.getHaving(), out, seen);
    }

    private static void extractFromFromClause(SqlNode from, List<SqlNode> out, Set<SqlNode> seen) {
        if (from == null) {
            return;
        }
        if (from instanceof SqlJoin) {
            SqlJoin join = (SqlJoin) from;
            extractFromFromClause(join.getLeft(), out, seen);
            extractFromFromClause(join.getRight(), out, seen);
            collectFromExpression(join.getCondition(), out, seen);
            return;
        }
        if (from instanceof SqlCall) {
            SqlCall call = (SqlCall) from;
            if (call.getOperator() == SqlStdOperatorTable.AS) {
                SqlNode wrapped = call.operand(0);
                if (wrapped instanceof SqlSelect) {
                    extractFromSelect((SqlSelect) wrapped, out, seen);
                } else {
                    extractFromFromClause(wrapped, out, seen);
                }
                return;
            }
        }
        if (from instanceof SqlSelect) {
            extractFromSelect((SqlSelect) from, out, seen);
            return;
        }
        if (from instanceof SqlBasicCall) {
            SqlBasicCall bc = (SqlBasicCall) from;
            if (bc.getOperator() == SqlStdOperatorTable.TABLESAMPLE) {
                extractFromFromClause(bc.operand(0), out, seen);
            }
        }
    }

    /**
     * 对表达式树：遇 AND/OR 则递归子操作数；遇 NOT 若含字面量则整段加入；其它若含字面量则整段加入。
     */
    private static void collectFromExpression(SqlNode node, List<SqlNode> out, Set<SqlNode> seen) {
        if (node == null) {
            return;
        }
        if (node instanceof SqlCall) {
            SqlCall call = (SqlCall) node;
            if (call.getOperator() == SqlStdOperatorTable.AND) {
                collectFromExpression(call.operand(0), out, seen);
                collectFromExpression(call.operand(1), out, seen);
                return;
            }
            if (call.getOperator() == SqlStdOperatorTable.OR) {
                collectFromExpression(call.operand(0), out, seen);
                collectFromExpression(call.operand(1), out, seen);
                return;
            }
            if (call.getOperator() == SqlStdOperatorTable.NOT) {
                if (containsLiteral(call) && seen.add(call)) {
                    out.add(call);
                }
                return;
            }
        }
        if (containsLiteral(node) && seen.add(node)) {
            out.add(node);
        }
    }

    /** 子树内是否出现 {@link SqlLiteral}（不含 {@code SqlDynamicParam}，需要时可扩展）。 */
    public static boolean containsLiteral(SqlNode node) {
        if (node == null) {
            return false;
        }
        Boolean hit = node.accept(LiteralFinder.INSTANCE);
        return Boolean.TRUE.equals(hit);
    }

    private static SqlSelect unwrapToSelect(SqlNode root) {
        SqlNode n = Objects.requireNonNull(root, "root");
        while (true) {
            if (n instanceof SqlSelect) {
                return (SqlSelect) n;
            }
            if (n instanceof SqlOrderBy) {
                n = ((SqlOrderBy) n).query;
                continue;
            }
            if (n instanceof SqlWith) {
                n = ((SqlWith) n).body;
                continue;
            }
            if (n instanceof SqlCall) {
                SqlCall c = (SqlCall) n;
                if (c.getOperator() == SqlStdOperatorTable.EXCEPT
                        || c.getOperator() == SqlStdOperatorTable.INTERSECT
                        || c.getOperator() == SqlStdOperatorTable.UNION
                        || c.getOperator() == SqlStdOperatorTable.UNION_ALL) {
                    return null;
                }
            }
            return null;
        }
    }

    private enum LiteralFinder implements SqlBasicVisitor<Boolean> {
        INSTANCE;

        @Override
        public Boolean visit(SqlLiteral literal) {
            return true;
        }

        @Override
        public Boolean visit(SqlIdentifier id) {
            return false;
        }

        @Override
        public Boolean visit(SqlCall call) {
            for (SqlNode op : call.getOperandList()) {
                if (op != null && Boolean.TRUE.equals(op.accept(this))) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public Boolean visit(SqlNodeList list) {
            for (SqlNode n : list) {
                if (n != null && Boolean.TRUE.equals(n.accept(this))) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * 将谓词中的字面量替换为占位符，便于日志对比（可选工具）。
     */
    public static SqlNode maskLiterals(SqlNode predicate) {
        return predicate.accept(new SqlShuttle() {
            @Override
            public SqlNode visit(SqlLiteral literal) {
                return SqlLiteral.createCharString("?", literal.getParserPosition());
            }
        });
    }
}
