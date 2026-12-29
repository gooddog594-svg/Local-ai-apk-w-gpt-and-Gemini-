package com.localai.workspace

import org.junit.Test

class GitHubPermissionPolicyTest {
    @Test fun readOnlyAllowsGetButManualModeAllowsReviewedWrite() {
        validateGitHubOperation("GET", networkAllowed = true, writesAllowed = false)
        validateGitHubOperation("POST", networkAllowed = true, writesAllowed = true)
    }

    @Test(expected = IllegalStateException::class)
    fun readOnlyRejectsPostBeforeNetwork() {
        GitHubHttpsTransport(null, networkAllowed = true, writesAllowed = false)
            .request("POST", "/repos/owner/repo/actions/runs/1/rerun")
    }

    @Test(expected = IllegalStateException::class)
    fun offlineRejectsGetBeforeNetwork() {
        GitHubHttpsTransport(null, networkAllowed = false, writesAllowed = true)
            .request("GET", "/repos/owner/repo")
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownMethodsNeverAllowed() {
        validateGitHubOperation("DELETE", networkAllowed = true, writesAllowed = true)
    }
}
