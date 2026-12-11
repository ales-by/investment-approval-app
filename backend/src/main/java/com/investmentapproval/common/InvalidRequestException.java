package com.investmentapproval.common;

/** The request breaks a business rule that bean validation cannot express. Maps to 400. */
public class InvalidRequestException extends RuntimeException {

	public InvalidRequestException(String message) {
		super(message);
	}

}
