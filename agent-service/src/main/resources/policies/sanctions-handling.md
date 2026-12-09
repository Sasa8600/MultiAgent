# Sanctions and Watchlist Handling (synthetic demo policy)

## POL-SAN-01 Potential match means hold
Any payment whose beneficiary or originator produces a POTENTIAL_MATCH against the watchlist must be held immediately. The payment must not be released, repaired or resubmitted by operations staff.

## POL-SAN-02 Escalate to Compliance
A held sanctions payment is escalated to the Compliance team using the ESCALATE_COMPLIANCE action. Only a compliance officer can release or reject it. Operations may add context but may not clear the match.

## POL-SAN-03 No tipping off
Do not tell the customer or the beneficiary that the payment was held for sanctions reasons. Customer messages must use neutral wording such as "your payment is under routine review".

## POL-SAN-04 Name variants
Company suffixes (Ltd, Co, GmbH) and word order do not remove a match. A name that shares all significant words with a watchlist entry is treated as a potential match.
