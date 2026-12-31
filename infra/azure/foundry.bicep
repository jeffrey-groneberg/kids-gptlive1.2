metadata description = 'Microsoft Foundry with the four models and a project for the results of the evals.'

param location string
param tags object
param foundryName string
param logsId string

@description('Capacity of the director in thousands of tokens a minute. It reads about 14,000 tokens for every decision, and children ask a lot.')
param directorCapacity int

@description('Capacity of the helper in thousands of tokens a minute. It decides whether an answer still fits to what a child has said in the end.')
param helperCapacity int

@description('Paint with the older painter, because Azure also offers it inside the EU.')
param painterInEu bool

@description('Capacity of the painter in pictures a minute: a painted picture, and up to three attempts for a new shape.')
param painterCapacity int

// The app finds a model by its deployment name. "DataZoneStandard" keeps the processing inside the EU. "GlobalStandard" may use any
// region in the world.
var models = [
  {
    // Holds the spoken conversation.
    name: 'gpt-live-1.2'
    sku: 'DataZoneStandard'
    model: {
      format: 'OpenAI'
      name: 'gpt-live-1.2'
      version: '2026-12-18'
    }
    capacity: 1
  }
  {
    // Plans the animated scenes.
    name: 'gpt-6.2-sol'
    sku: 'DataZoneStandard'
    model: {
      format: 'OpenAI'
      name: 'gpt-6.2-sol'
      version: '2026-11-17'
    }
    capacity: directorCapacity
  }
  {
    // Supports safety checks and tools.
    name: 'gpt-6-luna'
    sku: 'DataZoneStandard'
    model: {
      format: 'OpenAI'
      name: 'gpt-6-luna'
      version: '2026-09-22'
    }
    capacity: helperCapacity
  }
]

// Two painters to choose from.
var painters = {
  // Still a preview, which Azure only offers as "GlobalStandard" and retires on 17 February 2027.
  newest: {
    name: 'mai-image-27-flash'
    sku: 'GlobalStandard'
    model: {
      format: 'Microsoft'
      name: 'MAI-Image-2.7-Flash'
      version: '2026-11-02'
    }
    capacity: painterCapacity
  }
  inEu: {
    name: 'mai-image-26-flash'
    sku: 'DataZoneStandard'
    model: {
      format: 'Microsoft'
      name: 'MAI-Image-2.6-Flash'
      version: '2026-07-31'
    }
    capacity: painterCapacity
  }
}
var painter = painterInEu ? painters.inEu : painters.newest

// Foundry User. Owner and Contributor can't call models.
var foundryUserRoleId = subscriptionResourceId(
  'Microsoft.Authorization/roleDefinitions',
  '53ca6127-db72-4b80-b1b0-d745d6d5456d'
)

resource foundry 'Microsoft.CognitiveServices/accounts@2026-09-01' = {
  name: foundryName
  location: location
  tags: tags
  kind: 'AIServices'
  sku: {
    name: 'S0'
  }
  identity: {
    type: 'SystemAssigned'
  }
  properties: {
    allowProjectManagement: true
    customSubDomainName: foundryName
    disableLocalAuth: true
    publicNetworkAccess: 'Enabled'
  }
}

// The default filter also stops harmless answers: a hunting dinosaur counts as violence, and in German the word for the tail of a
// cat is a vulgar one as well. If that happens to the voice, its whole session is over. So in these two categories, only clear
// cases are blocked. Everything else is as strict as in the default, and the app checks every sentence by itself, too.
resource filter 'Microsoft.CognitiveServices/accounts/raiPolicies@2026-09-01' = {
  parent: foundry
  name: 'family'
  properties: {
    basePolicyName: 'Microsoft.DefaultV2'
    mode: 'Blocking'
    contentFilters: [
      for item in [
        { name: 'Sexual', source: 'Prompt' }
        { name: 'Sexual', source: 'Completion' }
        { name: 'Violence', source: 'Prompt' }
        { name: 'Violence', source: 'Completion' }
      ]: {
        ...item
        enabled: true
        blocking: true
        severityThreshold: 'High'
      }
    ]
  }
}

// Foundry rejects parallel changes to the deployments of one resource.
@batchSize(1)
resource deployments 'Microsoft.CognitiveServices/accounts/deployments@2026-09-01' = [
  for item in concat(models, [painter]): {
    parent: foundry
    name: item.name
    sku: {
      name: item.sku
      capacity: item.capacity
    }
    properties: {
      model: item.model
      raiPolicyName: item.model.format == 'OpenAI' ? filter.name : null
    }
  }
]

// Keeps the grades of the evals and shows them in the Foundry portal. A project costs nothing.
resource project 'Microsoft.CognitiveServices/accounts/projects@2026-09-01' = {
  parent: foundry
  name: 'kids-gptlive'
  location: location
  tags: tags
  identity: {
    type: 'SystemAssigned'
  }
  properties: {
    displayName: 'Kids GPT Live'
  }
  dependsOn: [
    deployments
  ]
}

resource deployerAccess 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(foundry.id, deployer().objectId, foundryUserRoleId)
  scope: foundry
  properties: {
    description: 'Lets the person who deploys call the models from their own computer.'
    roleDefinitionId: foundryUserRoleId
    principalId: deployer().objectId
    principalType: empty(deployer().userPrincipalName) ? 'ServicePrincipal' : 'User'
  }
}

// The only stable version of this type is from 2016.
#disable-next-line use-recent-api-versions
resource foundryLogs 'Microsoft.Insights/diagnosticSettings@2021-05-01-preview' = {
  name: 'audit'
  scope: foundry
  properties: {
    workspaceId: logsId
    logs: [
      {
        category: 'Audit'
        enabled: true
      }
    ]
  }
}

output foundryName string = foundry.name
output painterDeployment string = painter.name
