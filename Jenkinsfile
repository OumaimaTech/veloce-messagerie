pipeline {
    agent any
    environment {
        IMAGE_NAME = 'oumaimatech/backend'
        IMAGE_TAG  = "${BRANCH_NAME}-${BUILD_NUMBER}"
    }
    stages {
        stage('Build et tests') {
            agent {
                docker {
                    image 'maven:3.9-eclipse-temurin-21'
                    reuseNode true
                }
            }
            steps {
                sh 'mvn -B -ntp -Dmaven.repo.local=.m2 -pl serveur -am clean verify'
            }
        }
        stage('Build image') {
            steps { sh 'docker build -t $IMAGE_NAME:$IMAGE_TAG .' }
        }
        stage('Push image') {
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'dockerhub-creds',
                    usernameVariable: 'DOCKER_USER',
                    passwordVariable: 'DOCKER_PASS'
                )]) {
                    sh 'echo $DOCKER_PASS | docker login -u $DOCKER_USER --password-stdin'
                }
                sh 'docker push $IMAGE_NAME:$IMAGE_TAG'
            }
        }
        stage('Latest et déploiement') {
            when { branch 'main' }
            steps {
                sh 'docker tag $IMAGE_NAME:$IMAGE_TAG $IMAGE_NAME:latest'
                sh 'docker push $IMAGE_NAME:latest'
                build job: '/infra-deploy', wait: false
            }
        }
    }
    post {
        always { sh 'docker logout' }
    }
}
