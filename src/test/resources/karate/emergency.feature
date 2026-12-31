Feature: Emergency microservice command-center and config RBAC

  Background:
    * url baseUrl

  Scenario: Unauthenticated emergency calls fail and command-center guards non-security residents
    * configure headers = null
    Given path '/api/emergency/command-center/dashboard'
    When method GET
    Then match [401, 403] contains responseStatus

    Given path '/api/emergency/command-center/dashboard'
    And header Authorization = 'Bearer ' + residentToken
    When method GET
    Then status 403

    Given path '/api/emergency/command-center/dashboard'
    And header Authorization = 'Bearer ' + adminToken
    When method GET
    Then status 200

    Given path '/api/emergency/config'
    And header Authorization = 'Bearer ' + adminToken
    When method GET
    Then status 200
