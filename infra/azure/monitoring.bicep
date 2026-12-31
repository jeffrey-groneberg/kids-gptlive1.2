metadata description = 'Where the app shows what it does: a workspace for logs, Application Insights for the traces, and a workbook with sessions and costs.'

param location string
param tags object
param logsName string
param insightsName string

@description('More than this per day is not stored. It protects you from a surprise on the invoice. A demo needs a few megabytes.')
param dailyLimitInGb int = 1

// Monitoring Metrics Publisher. Despite its name it covers traces as well.
var publisherRoleId = subscriptionResourceId(
  'Microsoft.Authorization/roleDefinitions',
  '3913510d-42f4-4e42-8a64-420c390055eb'
)

resource logs 'Microsoft.OperationalInsights/workspaces@2025-07-01' = {
  name: logsName
  location: location
  tags: tags
  properties: {
    sku: {
      name: 'PerGB2018'
    }
    retentionInDays: 30
    workspaceCapping: {
      dailyQuotaGb: dailyLimitInGb
    }
    features: {
      disableLocalAuth: true
    }
  }
}

resource insights 'Microsoft.Insights/components@2020-02-02' = {
  name: insightsName
  location: location
  tags: tags
  kind: 'web'
  properties: {
    Application_Type: 'web'
    WorkspaceResourceId: logs.id
    // The connection string alone is not enough to send something. So it is no secret.
    DisableLocalAuth: true
  }
}

resource workbook 'Microsoft.Insights/workbooks@2023-06-01' = {
  name: guid(insights.id, 'sessions-and-costs')
  location: location
  tags: tags
  kind: 'shared'
  properties: {
    displayName: 'Kids GPT Live: sessions and costs'
    category: 'workbook'
    sourceId: insights.id
    serializedData: replace(loadTextContent('workbook.json'), '{{application-insights}}', insights.id)
  }
}

resource deployerAccess 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(insights.id, deployer().objectId, publisherRoleId)
  scope: insights
  properties: {
    description: 'Lets the person who deploys send traces from their own computer.'
    roleDefinitionId: publisherRoleId
    principalId: deployer().objectId
    principalType: empty(deployer().userPrincipalName) ? 'ServicePrincipal' : 'User'
  }
}

output logsId string = logs.id
output insightsName string = insights.name
output connectionString string = insights.properties.ConnectionString
output workbookUrl string = '${environment().portal}/#@${tenant().tenantId}/resource${workbook.id}/workbook'
