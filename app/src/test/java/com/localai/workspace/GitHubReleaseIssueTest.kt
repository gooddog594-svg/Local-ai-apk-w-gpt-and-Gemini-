package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class GitHubReleaseIssueTest {
    private val target = GitHubTarget("owner/repo", "main")

    @Test fun listsPublishedReleaseAssetMetadataOnly() {
        val repository = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                assertEquals("/repos/owner/repo/releases?per_page=20", path)
                return """[
                    {"id":1,"tag_name":"v1","name":"Preview","prerelease":true,"draft":false,"assets":[{"name":"app.apk","size":200}]},
                    {"id":2,"tag_name":"draft","draft":true}
                ]"""
            }
        })
        val release = repository.releases(target).single()
        assertEquals("v1", release.tag)
        assertTrue(release.prerelease)
        assertEquals("app.apk", release.assets.single().name)
        assertEquals(200L, release.assets.single().bytes)
    }

    @Test fun filtersPullRequestsFromIssueListAndBoundsText() {
        val repository = GitHubRepository(object : GitHubTransport {
            override fun request(method: String, path: String, body: JSONObject?): String {
                assertEquals("GET", method)
                assertEquals("/repos/owner/repo/issues?state=open&per_page=30", path)
                return """[
                    {"number":1,"title":"Bug","body":"${"a".repeat(3500)}"},
                    {"number":2,"title":"PR","pull_request":{}}
                ]"""
            }
        })
        val issue = repository.openIssues(target).single()
        assertEquals(1, issue.number)
        assertEquals("Bug", issue.title)
        assertEquals(3000, issue.body.length)
    }
}
