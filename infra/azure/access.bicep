metadata description = 'Who the app is and who may open it: its managed identity and its Microsoft Entra app registration.'

extension microsoftGraphV1

param location string
param tags object
param identityName string
param appName string
param displayName string

@description('Sign-in names of the people who may open the app, in addition to whoever deploys.')
param allowedUsers string[]

resource identity 'Microsoft.ManagedIdentity/userAssignedIdentities@2024-11-30' = {
  name: identityName
  location: location
  tags: tags
}

resource registration 'Microsoft.Graph/applications@v1.0' = {
  // Deploying again updates the registration with this name instead of adding another one.
  uniqueName: appName
  displayName: displayName
  signInAudience: 'AzureADMyOrg'
  web: {
    redirectUris: [
      'https://${appName}.azurewebsites.net/.auth/login/aad/callback'
    ]
    implicitGrantSettings: {
      enableIdTokenIssuance: true
    }
  }

  // The managed identity vouches for the app, so there is no client secret to store or renew.
  resource trust 'federatedIdentityCredentials@v1.0' = {
    name: '${registration.uniqueName}/managed-identity'
    audiences: [
      'api://AzureADTokenExchange'
    ]
    issuer: '${environment().authentication.loginEndpoint}${tenant().tenantId}/v2.0'
    subject: identity.properties.principalId
  }
}

resource signIn 'Microsoft.Graph/servicePrincipals@v1.0' = {
  appId: registration.appId
}

resource people 'Microsoft.Graph/users@v1.0' existing = [
  for user in allowedUsers: {
    userPrincipalName: user
  }
]

output identityId string = identity.id
output identityName string = identity.name
output identityPrincipalId string = identity.properties.principalId
output identityClientId string = identity.properties.clientId
output signInClientId string = signIn.appId
output allowedIds string[] = [for i in range(0, length(allowedUsers)): people[i].id]
