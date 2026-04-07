package com.calcite.tool.sql;

import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rel.type.RelDataTypeFactory;
import org.apache.calcite.schema.impl.AbstractTable;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.sql.type.SqlTypeName;

/**
 * 为 {@link Demo} 注册最小表结构，供 {@link org.apache.calcite.sql.validate.SqlValidator} 解析列限定名。
 */
public final class DemoSqlCatalog {

    private DemoSqlCatalog() {
    }

    public static void registerDemoTables(SchemaPlus root) {
        root.add("EMP", new SimpleTable() {
            @Override
            public RelDataType getRowType(RelDataTypeFactory f) {
                return f.builder()
                        .add("EMPNO", SqlTypeName.INTEGER)
                        .add("DEPTNO", SqlTypeName.INTEGER)
                        .add("SAL", SqlTypeName.INTEGER)
                        .add("JOB", SqlTypeName.VARCHAR)
                        .add("MGR", SqlTypeName.INTEGER)
                        .add("COMM", SqlTypeName.INTEGER)
                        .build();
            }
        });
        root.add("DEPT", new SimpleTable() {
            @Override
            public RelDataType getRowType(RelDataTypeFactory f) {
                return f.builder()
                        .add("DEPTNO", SqlTypeName.INTEGER)
                        .add("LOC", SqlTypeName.VARCHAR)
                        .build();
            }
        });
        root.add("BONUS", new SimpleTable() {
            @Override
            public RelDataType getRowType(RelDataTypeFactory f) {
                return f.builder()
                        .add("EMPNO", SqlTypeName.INTEGER)
                        .add("AMT", SqlTypeName.INTEGER)
                        .build();
            }
        });
    }

    private abstract static class SimpleTable extends AbstractTable {
    }
}
