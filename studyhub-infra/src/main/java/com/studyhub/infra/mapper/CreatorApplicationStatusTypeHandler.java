package com.studyhub.infra.mapper;

import com.studyhub.domain.enums.CreatorApplicationStatus;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 将创作者申请状态枚举映射为兼容既有数据库的 TINYINT 编码。
 */
public class CreatorApplicationStatusTypeHandler extends BaseTypeHandler<CreatorApplicationStatus> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, CreatorApplicationStatus parameter,
                                    JdbcType jdbcType) throws SQLException {
        ps.setInt(i, parameter.getCode());
    }

    @Override
    public CreatorApplicationStatus getNullableResult(ResultSet rs, String columnName) throws SQLException {
        int code = rs.getInt(columnName);
        return rs.wasNull() ? null : CreatorApplicationStatus.fromCode(code);
    }

    @Override
    public CreatorApplicationStatus getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        int code = rs.getInt(columnIndex);
        return rs.wasNull() ? null : CreatorApplicationStatus.fromCode(code);
    }

    @Override
    public CreatorApplicationStatus getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        int code = cs.getInt(columnIndex);
        return cs.wasNull() ? null : CreatorApplicationStatus.fromCode(code);
    }
}
