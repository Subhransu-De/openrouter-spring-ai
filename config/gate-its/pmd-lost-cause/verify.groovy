def log = new File(basedir, 'build.log').text
for (rule in ['PreserveStackTrace', 'UnusedLocalVariable', 'UnnecessaryCast', 'CollapsibleIfStatements', 'SimplifyBooleanExpressions', 'SimplifyBooleanReturns']) {
	assert log.contains("Rule:${rule}") : "PMD did not fail on ${rule}"
}
