def log = new File(basedir, 'build.log').text
for (rule in ['PreserveStackTrace', 'UnusedLocalVariable', 'UnnecessaryCast', 'CollapsibleIfStatements', 'SimplifyBooleanExpressions', 'SimplifyBooleanReturns',
		'ReplaceSystemPropertyCalls', 'UseInstanceofPattern', 'UnnecessaryStringConcatenation']) {
	assert log.contains("Rule:${rule}") : "PMD did not fail on ${rule}"
}
