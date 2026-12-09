package com.eveningcodes.payops.orchestration;

/** An agent call failed (model error, timeout, unparsable output). The orchestrator hands the case to a human. */
public class AgentFailure extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String agent;

    public AgentFailure(String agent, Throwable cause) {
        super(agent + " failed: " + (cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage()), cause);
        this.agent = agent;
    }

    public String agent() {
        return agent;
    }
}
