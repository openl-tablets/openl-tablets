# SmartRules with a return column without a title that hides a result

The column without a title and the result column both have a value in a rule. The table never returns the second value,
so the column gets a warning. Another rule has only one of the two values, so the column is not an error:

- `someRules` — the other rule has a value in the result column only.
- `fewResults` — the other rules have a value in the column without a title only.
- `mergedResult` — the title of the result covers two columns, and the other rule has a value in the second one only.
- `secondUntitled` — two columns have no title, and the first one hides a value of the second one.
- `collectSomeRules` — the table collects the values of its rules.
- `rangeTitleNotMerged` — the title of a range stands over its lower limit only, so the table returns the upper limit.
