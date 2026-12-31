metadata description = 'Connects the app with a database in another region: a network for the app, and a private connection to the network of the database.'

param location string
param tags object
param networkName string
param databaseNetworkName string
param databaseZoneName string

resource network 'Microsoft.Network/virtualNetworks@2025-05-01' = {
  name: networkName
  location: location
  tags: tags
  properties: {
    addressSpace: {
      addressPrefixes: [
        // Connected networks must not share any addresses. The database has 10.0.0.0/24.
        '10.0.1.0/24'
      ]
    }
    subnets: [
      {
        name: 'snet-app'
        properties: {
          addressPrefix: '10.0.1.0/26'
          delegations: [
            {
              name: 'app-service'
              properties: {
                serviceName: 'Microsoft.Web/serverFarms'
              }
            }
          ]
        }
      }
    ]
  }

  resource appSubnet 'subnets' existing = {
    name: 'snet-app'
  }

  resource toDatabase 'virtualNetworkPeerings' = {
    name: 'to-database'
    properties: {
      allowVirtualNetworkAccess: true
      remoteVirtualNetwork: {
        id: databaseNetwork.id
      }
    }
  }
}

resource databaseNetwork 'Microsoft.Network/virtualNetworks@2025-05-01' existing = {
  name: databaseNetworkName

  resource toApp 'virtualNetworkPeerings' = {
    name: 'to-app'
    properties: {
      allowVirtualNetworkAccess: true
      remoteVirtualNetwork: {
        id: network.id
      }
    }
    dependsOn: [
      // A network only accepts one change at a time.
      network::toDatabase
    ]
  }
}

// Without this link, the app couldn't find the address of the database.
resource names 'Microsoft.Network/privateDnsZones@2024-06-01' existing = {
  name: databaseZoneName

  resource link 'virtualNetworkLinks' = {
    name: networkName
    location: 'global'
    tags: tags
    properties: {
      registrationEnabled: false
      virtualNetwork: {
        id: network.id
      }
    }
  }
}

output appSubnetId string = network::appSubnet.id
