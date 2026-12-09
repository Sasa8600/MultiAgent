# Payment Repair Rules (synthetic demo policy)

## POL-REP-01 Invalid beneficiary account
If the beneficiary IBAN fails the mod-97 checksum, operations must not guess a correction. The customer is asked to confirm the beneficiary details (REQUEST_CUSTOMER_INFO) before the payment is resubmitted.

## POL-REP-02 Currency mismatch
If the payment currency differs from the beneficiary account currency, the payment may be repaired and resubmitted (REPAIR_AND_RESUBMIT) in the beneficiary account currency using the customer's standing instruction, or by contacting the customer when no instruction exists.

## POL-REP-03 Repair evidence
Every repair must record the original value, the corrected value and the evidence used.
