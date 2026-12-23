package com.wego.testsupport;

import com.wego.domain.permission.PermissionChecker;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

/**
 * For a test whose PermissionChecker is a mock.
 *
 * A service asks "may this person …, else refuse" with one of the checker's require
 * methods. On a mock those would do nothing, and nobody would ever be refused. After
 * {@link #enforce}, they are the real ones: they ask the mock's canView / canEdit / … —
 * which the test answers as before — and refuse on a no.
 */
public final class TestPermissions {

    private TestPermissions() {
    }

    /**
     * @contract
     *   - pre: checker is a Mockito mock
     *   - post: requireView / requireEdit / requireMember / requireInvite / requireOwner
     *           throw ForbiddenException unless the question behind them is stubbed true
     */
    public static void enforce(PermissionChecker checker) {
        lenient().doCallRealMethod().when(checker).requireView(any(), any());
        lenient().doCallRealMethod().when(checker).requireEdit(any(), any());
        lenient().doCallRealMethod().when(checker).requireMember(any(), any());
        lenient().doCallRealMethod().when(checker).requireInvite(any(), any());
        lenient().doCallRealMethod().when(checker).requireOwner(any(), any(), any());
    }
}
