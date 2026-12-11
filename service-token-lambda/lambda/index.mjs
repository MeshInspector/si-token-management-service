export async function handler(request) {
  const secret = await readSecret(process.env.SERVICE_TOKEN_SECRET_PARAM);
  return issueToken(request, secret, process.env.TOKEN_SERVICE_URL);
}

// Imported here: the Lambda runtime has the SDK, the tests do not.
async function readSecret(name) {
  const { SSMClient, GetParameterCommand } = await import("@aws-sdk/client-ssm");
  const answer = await new SSMClient({}).send(new GetParameterCommand({ Name: name, WithDecryption: true }));
  return answer.Parameter.Value;
}

const ROOT_ADMIN = "root_admin";

export async function issueToken(request, secret, tokenServiceUrl) {
  const permissions = (request.permissions ?? []).filter((permission) => permission !== ROOT_ADMIN);
  const response = await fetch(`${tokenServiceUrl}/v1/tokens/service`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: secret },
    body: JSON.stringify({ ...request, permissions }),
  });
  if (!response.ok) {
    throw new Error(`Token service answered ${response.status}: ${await response.text()}`);
  }
  return response.json();
}
