pipeline {
    agent any
    options { disableConcurrentBuilds() }
    stages {
        stage('Deploy') {
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'dockerhub-creds',
                    usernameVariable: 'DOCKER_USER',
                    passwordVariable: 'DOCKER_PASS'
                )]) {
                    sh '''
                        echo $DOCKER_PASS | docker login -u $DOCKER_USER --password-stdin
                        docker compose pull
                        docker compose up -d
                        docker compose ps
                    '''
                }
            }
        }
    }
    post {
        always { sh 'docker logout' }
    }
}
