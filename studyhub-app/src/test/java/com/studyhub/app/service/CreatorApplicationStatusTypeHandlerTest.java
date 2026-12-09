package com.studyhub.app.service;

import com.studyhub.domain.enums.CreatorApplicationStatus;
import com.studyhub.infra.mapper.CreatorApplicationStatusTypeHandler;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreatorApplicationStatusTypeHandlerTest {

    private final CreatorApplicationStatusTypeHandler handler = new CreatorApplicationStatusTypeHandler();

    @Test
    void writesLegacyDatabaseCodes() throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);

        handler.setNonNullParameter(statement, 1, CreatorApplicationStatus.PENDING, null);
        handler.setNonNullParameter(statement, 2, CreatorApplicationStatus.APPROVED, null);
        handler.setNonNullParameter(statement, 3, CreatorApplicationStatus.REJECTED, null);

        verify(statement).setInt(1, 0);
        verify(statement).setInt(2, 1);
        verify(statement).setInt(3, 2);
    }

    @Test
    void readsLegacyDatabaseCodes() throws Exception {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getInt("status")).thenReturn(0, 1, 2);
        when(resultSet.wasNull()).thenReturn(false);

        assertEquals(CreatorApplicationStatus.PENDING, handler.getNullableResult(resultSet, "status"));
        assertEquals(CreatorApplicationStatus.APPROVED, handler.getNullableResult(resultSet, "status"));
        assertEquals(CreatorApplicationStatus.REJECTED, handler.getNullableResult(resultSet, "status"));
    }

    @Test
    void preservesNullDatabaseValues() throws Exception {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getInt("status")).thenReturn(0);
        when(resultSet.wasNull()).thenReturn(true);

        assertNull(handler.getNullableResult(resultSet, "status"));
    }
}
