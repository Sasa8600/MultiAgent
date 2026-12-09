# Returns and Closed Accounts (synthetic demo policy)

## POL-RET-01 Closed beneficiary account
When the beneficiary account is CLOSED the payment cannot be delivered. Return the funds to the originator (RETURN_TO_ORIGINATOR).

## POL-RET-02 Approval for returns
Every return needs a human approver, because it moves money back to the originator's account.

## POL-RET-03 Return reason
The return message states "beneficiary account closed" without exposing any detail about the beneficiary.
