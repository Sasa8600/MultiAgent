# Limits and Overrides (synthetic demo policy)

## POL-LIM-01 Daily limit
A payment is rejected when the amount used today plus the payment amount exceeds the account daily limit.

## POL-LIM-02 Temporary limit override
Operations may request a temporary limit increase (REQUEST_LIMIT_OVERRIDE). An override always needs a human approver, whatever the amount, and must be supported by a relationship manager's note.

## POL-LIM-03 No splitting
Never split a payment into smaller payments to get under a limit.
