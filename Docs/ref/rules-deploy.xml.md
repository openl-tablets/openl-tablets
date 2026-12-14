# OpenL Tablets — Rules Deployment Descriptor (`rules-deploy.xml`)

```xml
<rules-deploy>
    <!-- Indicates whether to provide a runtime context object to the service implementation. DEPRECATED -->
    <isProvideRuntimeContext>false</isProvideRuntimeContext>
    <!-- Unique logical name of the service to be exposed by OpenL Rule Services. -->
    <serviceName>my-pricing-service</serviceName>
    <!-- Base URL path segment for the service endpoint -->
    <url>pricing/common</url>
    <!-- Service version string to append to the base URL -->
    <version>2.0</version>
    <!-- Comma-separated list of deployment groups for selective deployment -->
    <groups>group1,group2</groups>
    <!-- Fully-qualified Java interface that the generated service will implement. -->
    <serviceClass>com.example.IPricingService</serviceClass>
    <!-- Fully-qualified class name of an AOP interceptor to apply to the service. DEPRECATED, Use <annotationTemplateClassName> -->
    <interceptingTemplateClassName>com.example.MyAnnotationTemplate</interceptingTemplateClassName>
    <!-- Fully-qualified class name of an annotation template to apply to the generated service class. -->
    <annotationTemplateClassName>com.example.MyAnnotationTemplate</annotationTemplateClassName>
    <!-- Publishers to expose the service through. Multiple publishers can be active simultaneously. -->
    <!-- If publishers is omitted, then defaults is `RESTFUL` according to the OpenL Rule Services config. -->
    <publishers>
        <publisher>KAFKA</publisher>
        <publisher>RESTFUL</publisher>
    </publishers>
    <!-- Arbitrary key-value pairs for custom configuration for the given deployment -->
    <configuration>
        <entry>
            <string>databinding.rootClassNames</string>
            <string>com.example.custom.mixin.JacksonMixIn, com.example.beans.Animals</string>
        </entry>
        <entry>
            <string>jackson.propertyNamingStrategy</string>
            <string>org.openl.rules.serialization.spr.LowerCamelCaseStrategy</string>
        </entry>
        <entry>
            <string>jackson.defaultDateFormat</string>
            <string>yyyy-MM-dd'T'HH:mm:ss.SSS'Z'</string>
        </entry>
        <entry>
            <string>jackson.serializationInclusion</string>
            <string>NON_EMPTY</string>
        </entry>
        <entry>
            <string>jackson.typingPropertyName</string>
            <string>_type</string>
        </entry>
        <entry>
            <string>jackson.jsonTypeInfoId</string>
            <string>NAME</string>
        </entry>
        <!-- DISABLED: no type property; OpenAPI results list a datatype with its children through anyOf -->
        <entry>
            <string>jackson.defaultTypingMode</string>
            <string>DISABLED</string>
        </entry>
        <entry>
            <string>jackson.failOnEmptyBeans</string>
            <string>false</string>
        </entry>
        <entry>
            <string>jackson.caseInsensitiveProperties</string>
            <string>false</string>
        </entry>
    </configuration>
</rules-deploy>
```

- **Publishers** — `RESTFUL` and `KAFKA`; a value OpenL does not know, such as the removed `RMI` and `WEBSERVICE`, is
  skipped when the file is read.
- **Removed elements** — `isProvideVariations`, `rmiServiceClass` and `rmiName` are ignored when the file is read.
- **Document type** — a file with a `<!DOCTYPE>` is not read, as if it were absent.
