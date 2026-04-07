package com.calcite.tool.sql;

import org.apache.calcite.config.CalciteConnectionConfig;
import org.apache.calcite.config.CalciteConnectionConfigImpl;
import org.apache.calcite.jdbc.CalciteSchema;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.prepare.CalciteCatalogReader;
import org.apache.calcite.rel.type.RelDataTypeSystem;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.sql.SqlConformanceEnum;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.validate.SqlValidator;
import org.apache.calcite.sql.validate.SqlValidatorUtil;

import java.util.Collections;
import java.util.Objects;
import java.util.Properties;

/**
 * 从 {@link SchemaPlus} 构造 {@link SqlValidator}，校验后 AST 中的 {@link org.apache.calcite.sql.SqlIdentifier}
 * 会带作用域解析出的限定名（通常为 <code>表别名.列名</code>）。
 */
public final class CalciteValidatorFactory {

    private CalciteValidatorFactory() {
    }

    public static SqlValidator create(SchemaPlus rootSchema) {
        JavaTypeFactoryImpl typeFactory = new JavaTypeFactoryImpl(RelDataTypeSystem.DEFAULT);
        CalciteSchema cs = Objects.requireNonNull(
                rootSchema.unwrap(CalciteSchema.class),
                "SchemaPlus 需由 Frameworks.createRootSchema 创建以支持 unwrap(CalciteSchema)");
        Properties props = new Properties();
        CalciteConnectionConfig config = new CalciteConnectionConfigImpl(props);
        CalciteCatalogReader catalogReader = new CalciteCatalogReader(
                cs,
                Collections.singletonList(""),
                typeFactory,
                config);
        return SqlValidatorUtil.newValidator(
                SqlStdOperatorTable.instance(),
                catalogReader,
                typeFactory,
                SqlConformanceEnum.DEFAULT);
    }
}
