#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -f ".env" ]; then
  set -a
  source ".env"
  set +a
fi

: "${MCP_URL:?Please set MCP_URL in .env or environment}"
: "${MCP_KEY:?Please set MCP_KEY in .env or environment}"

rpc() {
  curl -sS -X POST "$MCP_URL" \
    -H "Authorization: Bearer $MCP_KEY" \
    -H "Content-Type: application/json" \
    -H "Origin: https://muse.ai" \
    -d "$1"
}

echo "1. MCP initialize:"
rpc '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"CLI-Test","version":"1.0"}}}'
echo ""

echo "2. MCP tools/list:"
rpc '{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}'
echo ""

echo "3. MCP tools/call device_health:"
rpc '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"device_health","arguments":{"thought":"执行端到端连通性自检"}}}'
echo ""
