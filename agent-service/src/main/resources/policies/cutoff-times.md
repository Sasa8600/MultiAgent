# Channel Cut-off Times (synthetic demo policy)

## POL-CUT-01 CHAPS cut-off
CHAPS payments submitted after 16:00 UK time are not processed the same day.

## POL-CUT-02 Requeue
A payment that misses its cut-off is requeued for the next business day (REQUEUE_NEXT_BUSINESS_DAY). The next business day skips weekends and bank holidays. No customer contact is needed unless the payment is time-critical.

## POL-CUT-03 Faster Payments
Faster Payments run 24/7 and have no daily cut-off.
