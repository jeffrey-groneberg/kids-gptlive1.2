targetScope = 'subscription'

metadata description = 'Kids GPT Live showcase in one resource group: the models in Microsoft Foundry, the app on App Service and its database.'

@description('Name of the environment, for example demo. azd asks for it once and remembers it.')
@minLength(1)
@maxLength(64)
param environmentName string

@description('Region for all resources. Sweden Central is the only one in Europe that offers all four models.')
@allowed([
  'swedencentral'
])
@metadata({
  azd: {
    type: 'location'
    default: 'swedencentral'
  }
})
param location string

@description('Region for the database only. Choose another one if Azure has no free capacity for it. All of them are in the EU.')
@allowed([
  'swedencentral'
  'francecentral'
  'germanywestcentral'
  'italynorth'
  'northeurope'
  'polandcentral'
  'spaincentral'
  'westeurope'
])
param databaseLocation string = 'swedencentral'

@description('Sign-in names of up to 12 more people who may open the app, separated by commas. Whoever deploys is always allowed.')
param allowedUsers string = ''

@description('Set to false to create only the models, for running the app on your own computer.')
param hostApp bool = true

@description('Capacity of the director, the model that plans the scenes, in thousands of tokens a minute. Choose less if your quota is smaller.')
param directorCapacity int = 300

@description('Capacity of the helper, the small model for checks and tools, in thousands of tokens a minute. If it reaches its limit, the app plays answers that came too early.')
param helperCapacity int = 100

@description('Set to true to keep the painter inside the EU. By default, it is the newest one: a preview that may work in any region in the world.')
param painterInEu bool = false

@description('Capacity of the painter in pictures a minute. Choose less if your quota is smaller.')
param painterCapacity int = 4

@description('Image that azd deployed last. It keeps a working app running while you deploy again.')
param appImage string = ''

var workload = 'kidsgptlive'
// azd accepts longer names and more characters than some resource types do.
var env = take(toLower(replace(replace(replace(replace(environmentName, '_', '-'), '.', '-'), '(', ''), ')', '')), 16)
var name = '${workload}-${env}-${take(uniqueString(subscription().id, environmentName, location), 5)}'
// After a failed attempt, a network already exists in the first region. The same name isn't allowed in another one.
var databaseName = '${workload}-${env}-${take(uniqueString(subscription().id, environmentName, databaseLocation), 5)}'
var appName = 'app-${name}'
var tags = {
  app: workload
  env: env
  region: location
  criticality: 'low'
  'azd-env-name': environmentName
}

resource group 'Microsoft.Resources/resourceGroups@2025-04-01' = {
  name: 'rg-${name}'
  location: location
  tags: tags
}

// Runs first: if the tenant doesn't allow app registrations, the deployment stops before anything costs money.
module access 'access.bicep' = if (hostApp) {
  scope: group
  params: {
    location: location
    tags: tags
    identityName: 'id-${name}'
    appName: appName
    displayName: 'Kids GPT Live showcase (${environmentName})'
    allowedUsers: filter(map(split(allowedUsers, ','), user => trim(user)), user => !empty(user))
  }
}

module monitoring 'monitoring.bicep' = {
  scope: group
  params: {
    location: location
    tags: tags
    logsName: 'log-${name}'
    insightsName: 'appi-${name}'
  }
  dependsOn: [
    access
  ]
}

module foundry 'foundry.bicep' = {
  scope: group
  params: {
    location: location
    tags: tags
    foundryName: 'aif-${name}'
    logsId: monitoring.outputs.logsId
    directorCapacity: directorCapacity
    helperCapacity: helperCapacity
    painterInEu: painterInEu
    painterCapacity: painterCapacity
  }
}

module database 'database.bicep' = if (hostApp) {
  scope: group
  params: {
    location: databaseLocation
    tags: union(tags, { region: databaseLocation })
    networkName: 'vnet-${databaseName}'
    serverName: 'psql-${databaseName}'
    identityName: access!.outputs.identityName
    identityPrincipalId: access!.outputs.identityPrincipalId
  }
}

module appNetwork 'app-network.bicep' = if (hostApp && databaseLocation != location) {
  scope: group
  params: {
    location: location
    tags: tags
    networkName: 'vnet-${name}-app'
    databaseNetworkName: database!.outputs.networkName
    databaseZoneName: database!.outputs.zoneName
  }
}

module app 'app-service.bicep' = if (hostApp) {
  scope: group
  params: {
    location: location
    tags: tags
    appName: appName
    planName: 'asp-${name}'
    registryName: 'cr${replace(name, '-', '')}'
    appImage: appImage
    foundryName: foundry.outputs.foundryName
    painterDeployment: foundry.outputs.painterDeployment
    logsId: monitoring.outputs.logsId
    insightsName: monitoring.outputs.insightsName
    connectionString: monitoring.outputs.connectionString
    identityId: access!.outputs.identityId
    identityPrincipalId: access!.outputs.identityPrincipalId
    identityClientId: access!.outputs.identityClientId
    signInClientId: access!.outputs.signInClientId
    allowedIds: union([deployer().objectId], access!.outputs.allowedIds)
    subnetId: databaseLocation == location ? database!.outputs.appSubnetId : appNetwork!.outputs.appSubnetId
    databaseHost: database!.outputs.host
    databaseName: database!.outputs.databaseName
    databaseUser: database!.outputs.user
  }
}

@description('Name of the Foundry resource. The app reads it from the setting with the same name.')
output FOUNDRY_RESOURCE string = foundry.outputs.foundryName

@description('Name of the painter. The app reads it from the setting with the same name.')
output ASSIST_IMAGE_DEPLOYMENT string = foundry.outputs.painterDeployment

@description('Where the app sends its traces. It is no secret, because sending also needs a sign-in.')
output APPLICATIONINSIGHTS_CONNECTION_STRING string = monitoring.outputs.connectionString

@description('Sessions and their costs in the Azure portal.')
output WORKBOOK_URL string = monitoring.outputs.workbookUrl

@description('Registry that receives the image of the app.')
output AZURE_CONTAINER_REGISTRY_ENDPOINT string = hostApp ? app!.outputs.registryEndpoint : ''

@description('Address of the app.')
output APP_URL string = hostApp ? app!.outputs.appUrl : ''
