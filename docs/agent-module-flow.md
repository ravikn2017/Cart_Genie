# Agent module flow

Use this file to walk the `agent/` folder one module at a time. The diagram shows which module calls which. The lists under it name the functions those calls use.

Arrows mean "calls". The walk below starts at `app/main.py` and follows those calls.

## Module communication

```mermaid
flowchart TD
  browser["Shop UI"]
  main["app/main.py"]
  shopGraph["graph/shop_graph.py"]
  export["graph/export_graph.py"]
  bind["nodes/bind_customer.py"]
  load["nodes/load_shop_context.py"]
  assistant["nodes/assistant.py"]
  handoff["nodes/handoff.py"]
  fileRefund["nodes/file_refund.py"]
  explain["nodes/explain_result.py"]
  checks["refund/checks.py"]
  confirmation["refund/confirmation.py"]
  standIn["refund/stand_in_token.py"]
  java["tools/java_client.py"]
  mcp["mcp_client/refund_client.py"]
  model["llms/chat_model.py"]
  session["state/session_store.py"]
  agentState["state/agent_state.py"]
  markers["guards/injection_markers.py"]
  tracing["observability/tracing.py"]
  record["observability/record_client.py"]
  config["config.py"]
  javaApi["Java API"]
  refundMcp["Refund MCP server"]
  langfuse["Langfuse"]

  browser --> main
  main --> shopGraph
  main --> export
  main --> bind
  main --> session
  main --> tracing
  main --> record
  main --> markers
  main --> checks
  main --> confirmation
  confirmation --> checks
  export --> shopGraph
  shopGraph --> bind
  shopGraph --> load
  shopGraph --> assistant
  shopGraph --> handoff
  shopGraph --> fileRefund
  shopGraph --> explain
  shopGraph --> checks
  shopGraph --> agentState
  bind --> config
  bind --> agentState
  load --> java
  load --> agentState
  assistant --> model
  assistant --> checks
  assistant --> config
  assistant --> agentState
  handoff --> checks
  handoff --> config
  handoff --> agentState
  fileRefund --> checks
  fileRefund --> standIn
  fileRefund --> mcp
  fileRefund --> agentState
  explain --> agentState
  checks --> agentState
  standIn --> config
  java --> config
  java --> javaApi
  mcp --> config
  mcp --> refundMcp
  session --> config
  tracing --> config
  tracing --> langfuse
  record --> config
  record --> tracing
  record --> javaApi
  markers --> agentState
```

## One chat turn

1. `POST /chat` enters `app/main.py` `chat`.
2. `bearer_token` reads the header. `customer_id_from_token` decides whether this is a signed-in customer.
3. `session_store.get` loads that customer's messages and refund draft. A missing customer gets an empty session.
4. `chat_trace` wraps the turn. `_invoke_graph` calls `compiled_graph.invoke`.
5. The graph runs `bind_customer`. With no customer id it stops and the reply is the sign-in message.
6. Otherwise `load_shop_context` reads the catalog, reviews, this customer's orders, and the refund terms through `tools/java_client.py`.
7. `assistant` calls the model, updates the refund draft with `refund/checks.py`, and writes the reply.
8. `route_after_assistant` then ends the turn or calls `handoff`. If a refund is waiting, `_next_card` adds a refund card to the reply.
9. A Yes click enters `refund_decision` instead of `chat`. `claim_confirmation` uses up the card id, and `route_after_load` goes to `file_refund` without calling the model. `file_refund` mints a short agent token and calls `file_refund_request`. `explain_result` turns Java's status into the customer reply.
10. `session_store.save` keeps the conversation. `_save_turn_record` posts a masked flight record. A save failure does not change the reply.

`POST /chat/end` calls `session_store.end` for that customer and session.

## Walk order

Start at the HTTP entry and follow the calls. Each step is one file.

### 1. `app/main.py`

The HTTP entry. Startup calls `init_langfuse` and `export_graph_image`. Shutdown calls `shutdown_langfuse`.

- `health` returns ok.
- `chat` calls `bearer_token`, `customer_id_from_token`, `session_store.get`, and `_run_turn`.
- `refund_decision` calls `session_store.claim_confirmation`, then `_run_turn` for Yes, `_cancel_refund` for No, or `_refuse_click` for a used or outdated card.
- `_run_turn` calls `chat_trace`, `_invoke_graph`, `_next_card`, `_save_session`, and `_save_turn_record`. `_next_card` calls `build_refund_card`.
- `end_chat` calls `bearer_token`, `customer_id_from_token`, and `session_store.end`.
- `_save_turn_record` calls `_flight_record`, `mask_data`, and `save_flight_record`.
- `_flight_record` calls `_route`, `_shop_reads`, `_refund_summary`, `find_injection_markers`, and `latest_human_text`.
- `_route` and `_refund_summary` call `_refund_attempted`.

### 2. `graph/export_graph.py`

Called once at startup from `app/main.py`. `export_graph_image` calls `mermaid_source` and `mermaid_hash`, and reads `compiled_graph`.

### 3. `graph/shop_graph.py`

Called by `_invoke_graph` through `compiled_graph`. `build_shop_graph` wires the nodes. `route_after_bind` chooses load, handoff, or stop. `route_after_load` sends a Yes click to `file_refund` and everything else to `assistant`. `route_after_assistant` chooses handoff or stop.

### 4. `nodes/bind_customer.py`

Called by the graph, and `customer_id_from_token` is also called by `app/main.py`. `bind_customer` and `customer_id_from_token` both use `_customer_id_from_token`, which calls `jwt_secret`.

### 5. `state/session_store.py`

Called by `app/main.py`. Functions: `get`, `claim_confirmation`, `save`, `end`, `reset`. Helpers: `_key`, `_expired`, `_live`, `_copy`, `_copy_messages`. `_expired` calls `session_idle_seconds`.

### 6. `observability/tracing.py`

Called by `app/main.py` and `record_client`. Functions: `init_langfuse`, `shutdown_langfuse`, `chat_trace`, `mask_data`, `tracing_enabled`, `mask_otel_spans`. Helpers: `_mask_text`, `_normalize_langfuse_env`, `_env_value`. `tracing_enabled` and `init_langfuse` call `load_env`.

### 7. `observability/record_client.py`

Called by `_save_turn_record`. `save_flight_record` calls `mask_data`, `java_api_base_url`, and `agent_recorder_key`, then posts to the Java API.

### 8. `guards/injection_markers.py`

Called by the flight record when the graph result has no findings. `find_injection_markers` calls `_scan`.

### 9. `refund/checks.py`

`app/main.py` calls `latest_human_text`. The assistant, the graph router, `file_refund`, and `handoff` call the rest. It only reads `AgentState`. Functions, in the order a refund uses them:

- `latest_human_text`, `normalize_proposal`, `mark_whole_order_from_message`, `is_refund_conversation`, `is_cancel_message`, `merge_proposal`
- `missing_refund_fact`, `refund_follow_up_limit`, `order_follow_up_limit`, `follow_up_limit`, `stall_offer_reply`
- `is_confirmation_message`, `confirmation_reply`, `partial_refund_notes`, `missing_fact_reply`
- `find_order`, `order_lines`, `find_line`, `resolve_line`, `order_item_label`, `line_total_cents`, `is_partial`, `resolved_amount_cents`, `map_proposal_to_java`
- `customer_said_whole_order`, `correct_whole_order_flag`, `named_order_lines`, `several_partials_requested`, `unsupported_item_return`
- `parse_created_at`, `validate_refund_facts`, `validate_proposal`, `_check_facts`
- `empty_proposal`, `_order_item_names`

`refund/confirmation.py` sits beside it. `build_refund_card` turns the stored refund into the card the customer clicks.

### 10. `nodes/load_shop_context.py`

Called by the graph after a customer is bound. `load_shop_context` calls `_read` for each Java read. `_read` calls `_unpack` and the matching function in `java_client`.

### 11. `tools/java_client.py`

Called by `load_shop_context`. Functions: `get_inventory`, `get_product_reviews`, `get_orders`, `get_refund_terms`. They all call `_get`, which calls `java_api_base_url`.

### 12. `nodes/assistant.py`

Called by the graph. `assistant` calls `get_chat_model`, `build_system_prompt`, `recent_messages`, `_model_context`, `_refund_turn`, `_stall_update`, and `customer_facing_reply`. A shop load failure calls `_load_error_turn` instead of the model. `_refund_turn` calls `_refund_reply` and the refund checks. `customer_facing_reply` calls `_customer_id_labels`, `_order_item_label`, and `_order_customer_label`. `_stall_update` calls `missing_refund_fact` and `stall_offer_reply`.

### 13. `llms/chat_model.py`

Called by `assistant`. `get_chat_model` builds the model once. `reset_chat_model` is for tests.

### 14. `nodes/handoff.py`

Called by the graph. `handoff` calls `_reason`, `_customer_need`, and `support_phone`. `_customer_need` calls `latest_human_text` and `_safe_summary`.

### 15. `nodes/file_refund.py`

Called by the graph only after the customer clicked Yes on the refund card. `file_refund` calls `normalize_proposal`, `find_order`, `map_proposal_to_java`, `validate_proposal`, `mint_agent_token`, and `file_refund_request`. A Java refusal calls `_failed`, `_safe_java_reason`, and `waiting_reply`. `waiting_reply` calls `order_item_label`.

### 16. `refund/stand_in_token.py`

Called by `file_refund`. `mint_agent_token` calls `jwt_secret`.

### 17. `mcp_client/refund_client.py`

Called by `file_refund`. `file_refund_request` calls `_file_refund_async`, which lists tools, checks `load_pin` and `tool_hash`, then calls the refund MCP server. Helpers: `canonical_tool`, `_tools_from_list`, `_payload_from_call`, `_error`, `_success`.

### 18. `nodes/explain_result.py`

Called by the graph after `file_refund`. `explain_result` reads `refund_result` and writes the customer sentence.

### 19. `state/agent_state.py`

The graph state shape. `add_records` appends tool calls and findings from more than one node.

### 20. `config.py`

Read by the modules above when they need a setting. Functions: `load_env`, `jwt_secret`, `java_api_base_url`, `agent_recorder_key`, `session_idle_seconds`, `support_phone`.

## Tests

`agent/tests/` calls the modules above. Comment those after the module they cover. `conftest.py` supplies the fake shop, tokens, and session reset.
