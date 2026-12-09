# Duplicate Payment Handling (synthetic demo policy)

## POL-DUP-01 Definition
Two payments are duplicates when originator account, beneficiary account, amount and currency are identical and they were submitted within 24 hours of each other.

## POL-DUP-02 Cancel the later payment
When a confirmed duplicate exists and the earlier payment has already settled, cancel the later payment (CANCEL_DUPLICATE). Never cancel a settled payment.

## POL-DUP-03 Notify the originator
The originator is told which payment was cancelled and which reference settled, so they can reconcile.
