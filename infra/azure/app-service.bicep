metadata description = 'Runs the app as one Linux container on App Service. Only the people on the list can open it.'

param location string
param tags object
param appName string
param planName string
param registryName string
param foundryName string
param painterDeployment string
param logsId string
param insightsName string
param connectionString string
param identityId string
param identityPrincipalId string
param identityClientId string
param subnetId string
param databaseHost string
param databaseName string
param databaseUser string

@description('Image to run. Empty until the app is deployed for the first time.')
param appImage string

@description('Client ID of the Microsoft Entra app registration.')
param signInClientId string

@description('Object IDs of the people who may open the app. An empty list would let in the whole tenant, so it is rejected. App Service accepts 500 characters, which are 13 people.')
@minLength(1)
@maxLength(13)
param allowedIds string[]

@description('Size of the App Service plan. It needs a dedicated tier, because the app has to stay loaded during a conversation.')
param planSku string = 'B2'

var placeholderImage = 'mcr.microsoft.com/appsvc/staticsite:latest'
var acrPullRoleId = subscriptionResourceId(
  'Microsoft.Authorization/roleDefinitions',
  '7f951dda-4ed3-4680-a7ca-43fe172d538d'
)
var foundryUserRoleId = subscriptionResourceId(
  'Microsoft.Authorization/roleDefinitions',
  '53ca6127-db72-4b80-b1b0-d745d6d5456d'
)

// Monitoring Metrics Publisher. Despite its name it covers traces as well.
var publisherRoleId = subscriptionResourceId(
  'Microsoft.Authorization/roleDefinitions',
  '3913510d-42f4-4e42-8a64-420c390055eb'
)

resource foundry 'Microsoft.CognitiveServices/accounts@2026-09-01' existing = {
  name: foundryName
}

resource insights 'Microsoft.Insights/components@2020-02-02' existing = {
  name: insightsName
}

resource registry 'Microsoft.ContainerRegistry/registries@2025-11-01' = {
  name: registryName
  location: location
  tags: tags
  sku: {
    name: 'Basic'
  }
  properties: {
    adminUserEnabled: false
  }
}

resource pullAccess 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(registry.id, identityPrincipalId, acrPullRoleId)
  scope: registry
  properties: {
    description: 'Lets the app pull its image.'
    roleDefinitionId: acrPullRoleId
    principalId: identityPrincipalId
    principalType: 'ServicePrincipal'
  }
}

resource modelAccess 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(foundry.id, identityPrincipalId, foundryUserRoleId)
  scope: foundry
  properties: {
    description: 'Lets the app call the models.'
    roleDefinitionId: foundryUserRoleId
    principalId: identityPrincipalId
    principalType: 'ServicePrincipal'
  }
}

resource traceAccess 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(insights.id, identityPrincipalId, publisherRoleId)
  scope: insights
  properties: {
    description: 'Lets the app send its traces.'
    roleDefinitionId: publisherRoleId
    principalId: identityPrincipalId
    principalType: 'ServicePrincipal'
  }
}

resource plan 'Microsoft.Web/serverfarms@2025-03-01' = {
  name: planName
  location: location
  tags: tags
  kind: 'linux'
  sku: {
    name: planSku
    // The app keeps running conversations in its memory, so there can only be one of it.
    capacity: 1
  }
  properties: {
    reserved: true
  }
}

resource app 'Microsoft.Web/sites@2025-03-01' = {
  name: appName
  location: location
  // azd finds the app by this tag.
  tags: union(tags, { 'azd-service-name': 'app' })
  kind: 'app,linux,container'
  identity: {
    type: 'UserAssigned'
    userAssignedIdentities: {
      '${identityId}': {}
    }
  }
  properties: {
    serverFarmId: plan.id
    httpsOnly: true
    clientAffinityEnabled: false
    publicNetworkAccess: 'Enabled'
    // The way to the database. Everything else, like the models, is still reached over the public addresses of Azure.
    virtualNetworkSubnetId: subnetId
    siteConfig: {
      linuxFxVersion: 'DOCKER|${empty(appImage) ? placeholderImage : appImage}'
      acrUseManagedIdentityCreds: true
      acrUserManagedIdentityID: identityClientId
      alwaysOn: true
      healthCheckPath: '/'
      http20Enabled: true
      ftpsState: 'Disabled'
      minTlsVersion: '1.3'
      scmMinTlsVersion: '1.3'
      appSettings: [
        {
          name: 'FOUNDRY_RESOURCE'
          value: foundryName
        }
        {
          name: 'ASSIST_IMAGE_DEPLOYMENT'
          value: painterDeployment
        }
        {
          name: 'APPLICATIONINSIGHTS_CONNECTION_STRING'
          value: connectionString
        }
        {
          // Tells the Azure Identity library which identity to use.
          name: 'AZURE_CLIENT_ID'
          value: identityClientId
        }
        {
          // Lets the sign-in use the managed identity in place of a client secret.
          name: 'OVERRIDE_USE_MI_FIC_ASSERTION_CLIENTID'
          value: identityClientId
        }
        {
          name: 'WEBSITES_PORT'
          value: '8080'
        }
        {
          // Everything worth keeping is in the database, so the app needs no file share.
          name: 'WEBSITES_ENABLE_APP_SERVICE_STORAGE'
          value: 'false'
        }
        {
          // See application-postgresql.yaml.
          name: 'SPRING_PROFILES_ACTIVE'
          value: 'postgresql'
        }
        {
          name: 'DATABASE_HOST'
          value: databaseHost
        }
        {
          name: 'DATABASE_NAME'
          value: databaseName
        }
        {
          name: 'DATABASE_USER'
          value: databaseUser
        }
      ]
    }
  }
  dependsOn: [
    pullAccess
    modelAccess
    traceAccess
  ]
}

resource signIn 'Microsoft.Web/sites/config@2025-03-01' = {
  parent: app
  name: 'authsettingsV2'
  properties: {
    platform: {
      enabled: true
    }
    globalValidation: {
      requireAuthentication: true
      unauthenticatedClientAction: 'RedirectToLoginPage'
    }
    identityProviders: {
      azureActiveDirectory: {
        enabled: true
        registration: {
          clientId: signInClientId
          clientSecretSettingName: 'OVERRIDE_USE_MI_FIC_ASSERTION_CLIENTID'
          openIdIssuer: '${environment().authentication.loginEndpoint}${tenant().tenantId}/v2.0'
        }
        validation: {
          defaultAuthorizationPolicy: {
            allowedPrincipals: {
              identities: allowedIds
            }
          }
        }
      }
    }
    login: {
      tokenStore: {
        enabled: false
      }
    }
  }
}

resource noFtpPassword 'Microsoft.Web/sites/basicPublishingCredentialsPolicies@2025-03-01' = {
  parent: app
  name: 'ftp'
  properties: {
    allow: false
  }
}

resource noDeploymentPassword 'Microsoft.Web/sites/basicPublishingCredentialsPolicies@2025-03-01' = {
  parent: app
  name: 'scm'
  properties: {
    allow: false
  }
}

// The console output of the app is left out on purpose: it could contain what a child said.
#disable-next-line use-recent-api-versions
resource appLogs 'Microsoft.Insights/diagnosticSettings@2021-05-01-preview' = {
  name: 'access-and-audit'
  scope: app
  properties: {
    workspaceId: logsId
    logs: [
      for category in [
        'AppServiceHTTPLogs'
        'AppServiceAuditLogs'
        'AppServiceAuthenticationLogs'
        'AppServicePlatformLogs'
      ]: {
        category: category
        enabled: true
      }
    ]
  }
}

output registryEndpoint string = registry.properties.loginServer
output appUrl string = 'https://${app.properties.defaultHostName}'
