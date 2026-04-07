package com.calcite.tool;

import com.calcite.tool.sql.CalciteValidatorFactory;
import com.calcite.tool.sql.DemoSqlCatalog;
import com.calcite.tool.sql.PredicateWithLiteralExtractor;
import org.apache.calcite.config.Lex;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.validate.SqlValidator;
import org.apache.calcite.tools.Frameworks;

/**
 * 示例：解析 SQL → SqlValidator 校验（列带表别名限定）→ 抽取「含常量」谓词。
 */
public final class Demo {

    public static void main(String[] args) throws Exception {
        String sql = ""
                + "SELECT * "
                + "FROM emp e "
                + "JOIN dept d ON e.deptno = d.deptno AND d.loc = 'NYC' "
                + "LEFT JOIN (SELECT * FROM bonus WHERE amt > 100) b ON e.empno = b.empno "
                + "WHERE e.sal > 5000 "
                + "  AND (e.job = 'CLERK' OR e.mgr IS NULL) "
                + "  AND NOT (e.comm < 0)";

        SqlParser parser = SqlParser.create(sql, SqlParser.config().withLex(Lex.JAVA));
        SqlNode node = parser.parseQuery();

        SchemaPlus root = Frameworks.createRootSchema(true);
        DemoSqlCatalog.registerDemoTables(root);
        SqlValidator validator = CalciteValidatorFactory.create(root);

        System.out.println("--- 未校验（列多为用户写法）---");
        for (SqlNode p : PredicateWithLiteralExtractor.extract(node)) {
            System.out.println(p);
        }

        System.out.println("\n--- 校验后（列一般为 别名.列）---");
        for (SqlNode p : PredicateWithLiteralExtractor.extract(node, validator)) {
            System.out.println(p);
        }
    }
}
