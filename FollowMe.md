# PDFReader --- PDF Question Answering with RAG

A Spring Boot application that ingests PDF documents, extracts their
text, stores vector embeddings in Qdrant, retrieves relevant passages
for a user's question, and uses an OpenAI chat model to generate an
answer grounded in the retrieved content.

> **Project status:** Development setup. The README reflects the project
> structure and configuration discussed so far. Confirm the dependency
> versions and API signatures against the versions in your `pom.xml` if
> you change them.

## 1. Technology stack

  Component                             Purpose
  ------------------------------------- -----------------------------------------
  Java 21                               Application runtime
  Spring Boot 4.0.3                     Application framework
  Spring AI 2.0.0-M2                    AI model and vector-store integration
  OpenAI                                Chat completions and text embeddings
  Apache Tika / Spring AI Tika reader   PDF text extraction
  Qdrant                                Vector database for document embeddings
  Maven                                 Build and dependency management
  Spring Web                            REST API

PostgreSQL is **not required** for the basic PDF-to-RAG flow. It is only
needed if you retain and use the JDBC chat-memory repository starter.

## 2. High-level architecture

``` text
                   APPLICATION STARTUP
                           |
                           v
                    PDFLoader
                           |
                           v
                     indus.pdf
                           |
                           v
                  Apache Tika Reader
                           |
                           v
                  Extracted Documents
                           |
                           v
                  OpenAI Embedding Model
                           |
                           v
                        Qdrant
                 (test-knowledge-base)


                     USER QUESTION
                           |
                           v
                 GET /pdf-doc/read
                           |
                           v
                  Vector similarity search
                     (top 3 results)
                           |
                           v
                  Relevant PDF passages
                           |
                           v
                 Prompt template + question
                           |
                           v
                    OpenAI Chat Model
                           |
                           v
                   Generated answer
```

## 3. Prerequisites

Install and configure:

-   JDK 21
-   Maven (the project has been developed with Maven 3.9.x)
-   Docker Desktop, if running Qdrant through Docker
-   An OpenAI API key
-   IntelliJ IDEA or another Java IDE

Verify Java and Maven:

``` bash
java -version
mvn -version
```

Make sure Maven is also using JDK 21.

## 4. Project structure

The relevant files should be organised approximately as follows:

``` text
PDFReader/
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/reader/PDFReader/
│   │   │       ├── PdfReaderApplication.java
│   │   │       ├── config/
│   │   │       │   └── AIConfig.java
│   │   │       ├── controller/
│   │   │       │   └── PDFController.java
│   │   │       └── ... 
│   │   └── resources/
│   │       ├── application.yaml
│   │       ├── indus.pdf
│   │       └── prompts/
│   │           └── systemDataPrompt.st
│   └── test/
├── pom.xml
└── README.md
```

Your actual package names may differ. Keep the configuration class under
the package scanned by `PdfReaderApplication`.

## 5. Configuration

### 5.1 `application.yaml`

Spring Boot automatically loads `application.yaml` or `application.yml`
from `src/main/resources`. A file named `app.yaml` is not loaded by
default unless you explicitly configure it.

Example configuration based on the current project:

``` yaml
spring:
  application:
    name: PDFReader

  ai:
    openai:
      api-key: ${OPENAI_API_KEY}

    vectorstore:
      qdrant:
        host: localhost
        port: 6334
        collection-name: test-knowledge-base
        initialize-schema: true

  docker:
    compose:
      stop:
        command: DOWN
```

The JDBC chat-memory configuration is intentionally omitted here. Add it
only if you are using the JDBC chat-memory repository and have
configured a relational database.

**Do not hardcode your OpenAI API key or commit it to Git.**

Set the environment variable before running the application.

PowerShell:

``` powershell
$env:OPENAI_API_KEY="your_actual_api_key"
mvn spring-boot:run
```

For IntelliJ IDEA, add this to the Run Configuration's environment
variables:

``` text
OPENAI_API_KEY=your_actual_api_key
```

Qdrant commonly exposes port `6333` for its HTTP API and `6334` for
gRPC. Confirm which transport and port your Spring AI Qdrant integration
is configured to use. The example above retains the project's configured
port.

### 5.2 Run Qdrant

If you use Docker, one example is:

``` bash
docker run -d \
  --name qdrant \
  -p 6333:6333 \
  -p 6334:6334 \
  qdrant/qdrant
```

Check that the container is running:

``` bash
docker ps
```

## 6. Maven dependencies

The project has been using these Spring AI starters and modules:

-   `spring-ai-starter-model-openai`
-   `spring-ai-starter-vector-store-qdrant`
-   `spring-ai-tika-document-reader`
-   `spring-ai-vector-store`
-   `spring-ai-rag`
-   `spring-ai-advisors-vector-store`
-   `spring-ai-starter-model-chat-memory-repository-jdbc` (optional;
    requires a configured database)

The Spring AI BOM is used to manage Spring AI dependency versions. Keep
Spring AI modules on a compatible release line.

The JDBC chat-memory starter can trigger Spring Boot datasource
auto-configuration. If you do not need JDBC-backed chat history, remove
that starter rather than adding an unused database solely to make the
application start.

## 7. ChatClient configuration

A `ChatClient` bean can be created from Spring AI's auto-configured
`ChatClient.Builder`.

Example `AIConfig.java`:

``` java
package com.reader.PDFReader.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AIConfig {

    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder.build();
    }
}
```

Ensure the OpenAI starter is present, the API key is configured, and
this class is within component scanning.

## 8. PDF ingestion

`PDFLoader` is responsible for loading the PDF when the application
starts and adding the extracted documents to the vector store.

Important implementation points:

-   Use `org.springframework.core.io.Resource`, not
    `jakarta.annotation.Resource`.
-   Pass the actual `Resource` object to `TikaDocumentReader`; do not
    pass `String.valueOf(resource)`.
-   Ensure the PDF is under `src/main/resources` and the classpath
    location matches its filename.
-   Ensure Qdrant is available before ingestion runs.

Illustrative implementation (adjust the `TikaDocumentReader` constructor
if the exact Spring AI release you use has a different signature):

``` java
package com.reader.PDFReader.config;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.List;

@Component
public class PDFLoader {

    private final VectorStore vectorStore;

    @Value("classpath:/indus.pdf")
    private Resource resource;

    public PDFLoader(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @PostConstruct
    public void loadPDFOnStartup() {
        TikaDocumentReader reader = new TikaDocumentReader(resource);
        List<Document> documents = reader.get();
        vectorStore.add(documents);
    }
}
```

If your selected Spring AI version requires a reader configuration
argument, use the constructor signature provided by that version.

## 9. PDF question-answering API

The controller exposes:

``` http
GET /pdf-doc/read?prompt=your-question
```

Example:

``` bash
curl --get "http://localhost:8080/pdf-doc/read" \
  --data-urlencode "prompt=What does the document say about the topic?"
```

The endpoint performs these steps:

1.  Accepts a question through the `prompt` request parameter.
2.  Creates a `SearchRequest`.
3.  Retrieves the top three semantically similar documents from Qdrant.
4.  Extracts the text from the retrieved documents.
5.  Supplies those passages to the system prompt template.
6.  Sends the user's question and retrieved context to the chat model.
7.  Returns the generated answer.

Illustrative controller:

``` java
package com.reader.PDFReader.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.ai.chat.memory.ChatMemory.CONVERSATION_ID;

@RestController
@RequestMapping("/pdf-doc")
public class PDFController {

    private final ChatClient chatClient;
    private final VectorStore vectorStore;

    @Value("classpath:prompts/systemDataPrompt.st")
    private Resource template;

    public PDFController(ChatClient chatClient, VectorStore vectorStore) {
        this.chatClient = chatClient;
        this.vectorStore = vectorStore;
    }

    @GetMapping("/read")
    public String processPDF(@RequestParam String prompt) {

        SearchRequest searchRequest = SearchRequest.builder()
                .query(prompt)
                .topK(3)
                .build();

        List<Document> documents =
                vectorStore.similaritySearch(searchRequest);

        List<String> retrievedText = new ArrayList<>();

        for (Document document : documents) {
            retrievedText.add(document.getText());
        }

        return chatClient.prompt()
                .system(systemSpec -> systemSpec
                        .text(template)
                        .param("documents", retrievedText))
                .advisors(advisorSpec ->
                        advisorSpec.param(CONVERSATION_ID, "Abhijit"))
                .user(prompt)
                .call()
                .content();
    }
}
```

The `CONVERSATION_ID` advisor parameter is only useful when a compatible
chat-memory advisor is configured. If you are not using chat memory,
remove that advisor configuration.

## 10. Prompt template

Create:

``` text
src/main/resources/prompts/systemDataPrompt.st
```

A simple starting template:

``` text
You are an assistant that answers questions using the supplied document context.

Use the following retrieved passages to answer the user's question:

{documents}

Instructions:
- Base your answer on the supplied context.
- If the context does not contain the answer, say that the document does not provide enough information.
- Do not invent facts or references.
- Give a clear and concise answer.
```

The `{documents}` placeholder must match the
`.param("documents", retrievedText)` name in the controller.

## 11. Build and run

From the project root:

``` bash
mvn clean
mvn -U package
```

Run the application:

``` bash
mvn spring-boot:run
```

Or run `PdfReaderApplication` from IntelliJ after setting
`OPENAI_API_KEY` and starting Qdrant.

## 12. Common startup issues

### A. OpenAI API key is missing

Typical message:

``` text
OpenAI API key must be set.
```

Check:

-   The YAML property is `spring.ai.openai.api-key`.
-   The environment variable `OPENAI_API_KEY` is set in the same process
    that starts the application.
-   The environment variable name is spelled consistently.

### B. Wrong `Resource` import

Use:

``` java
import org.springframework.core.io.Resource;
```

Do not use `jakarta.annotation.Resource` as the type of a Spring
classpath resource.

### C. `ChatClient` bean not found

Check:

-   `spring-ai-starter-model-openai` is present.
-   The OpenAI API key is configured.
-   The `AIConfig` class is in a package scanned by Spring Boot.
-   The application context can create the OpenAI `ChatModel` and
    `ChatClient.Builder`.

### D. Datasource URL is missing

Typical message:

``` text
Failed to configure a DataSource: 'url' attribute is not specified
```

This can occur when JDBC dependencies are on the classpath but no
datasource is configured. If JDBC chat memory is not currently required,
remove the JDBC chat-memory starter. Otherwise, add a database driver
and configure `spring.datasource.url`, username, and password.

### E. Qdrant connection failure

Check that the Qdrant container is running, the configured host and port
are reachable, and the configured port matches the transport used by the
Qdrant client.

### F. PDF resource not found

Check that `indus.pdf` is under `src/main/resources` and that the
classpath reference is correct.

## 13. Current scope and possible next steps

The current implementation is intended to demonstrate a basic
Retrieval-Augmented Generation (RAG) pipeline:

-   Load a PDF at application startup.
-   Extract document text using Apache Tika.
-   Generate embeddings.
-   Store document vectors in Qdrant.
-   Retrieve relevant passages for a question.
-   Generate an answer using an OpenAI chat model.

Potential future improvements:

-   Support uploading PDFs through a REST endpoint.
-   Split large documents into chunks before embedding.
-   Add metadata such as filename, page number, and document ID.
-   Avoid re-ingesting the same PDF on every application restart.
-   Add configurable similarity thresholds and retrieval counts.
-   Return source passages and metadata alongside the answer.
-   Add exception handling and request validation.
-   Add integration tests for ingestion, retrieval, and question
    answering.
-   Add persistent conversation history if required.

------------------------------------------------------------------------

## Notes

This README is a project setup and implementation guide based on the
configuration and code discussed during development. Review the exact
Spring AI 2.0.0-M2 APIs and dependency compatibility before copying
illustrative snippets into a different Spring AI release.
