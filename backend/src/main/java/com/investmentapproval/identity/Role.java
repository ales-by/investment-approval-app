package com.investmentapproval.identity;

/** Every user has exactly one role, so a requester can never approve and an approver can never request. */
public enum Role {

	REQUESTER, APPROVER

}
