package io.jmix.generator.addon

/** An add-on catalog with a free and a commercial entry, both for Jmix 3.0. */
val CATALOG_JSON = """
    {"appComponents":[
      {"id":"sample","name":"Sample","about":"Scheduling","description":"A sample add-on","commercial":false,
       "weight":760,"category":"Add-on","tags":["Maintenance","Integration"],"vendor":"<b>Haulmont</b>",
       "dependencies":[{"group":"demo","name":"sample-starter"},
         {"group":"demo","name":"sample-flowui-starter","versionRange":"(1.99.999-SNAPSHOT,)"},
         {"group":"demo","name":"sample-ui-starter"}],
       "compatibilityList":[{"platformRequirement":"3.0","artifactVersions":["3.0.0","3.0.1","3.0.999-SNAPSHOT"]}]},
      {"id":"paid","name":"Paid","about":"Commercial workflow support.","commercial":true,
       "dependencies":[{"group":"demo","name":"paid-starter"}],
       "compatibilityList":[{"platformRequirement":"3.0","artifactVersions":["3.0.1"]}]}
    ]}
""".trimIndent()
